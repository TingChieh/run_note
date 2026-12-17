import { describe, expect, it, vi } from 'vitest';
import {
  parseDoseDraft,
  parseMedicationDraft,
  updateRestoredDraft,
  type DoseForm,
  type Form,
  type Panel,
} from '#lib/components/wellbeing-drafts.ts';

const id = '00000000-0000-4000-8000-000000000001';
const form: Form = {
  id: null,
  name: '示例',
  countUnit: '颗',
  box: '28',
  strength: '2.',
  strengthUnit: 'mg',
  usual: '',
  regimen: 'scheduled',
  boxes: '',
  loose: '',
  effects: ['头晕'],
  effectText: '尚未添加',
};
const dose: DoseForm = {
  id,
  medicationId: null,
  name: '示例',
  pills: '',
  custom: true,
  byAmount: true,
  amount: '0.',
  amountUnit: 'mg',
  stale: false,
  time: '08:00',
  regimen: 'as_needed',
  note: '未保存',
  effects: ['头晕'],
  other: '待补充',
};
const panel: Panel = {
  id,
  kind: 'batch',
  boxes: '',
  pills: '',
  start: '2026-11-26',
  end: '2026-11-28',
  times: ['08:00', ''],
  perDose: '1.',
  note: '待补充',
};

describe('wellbeing drafts', () => {
  it('only advances an existing draft and removes a replayable create if the replacement fails', () => {
    const key = 'wellbeing-dose:2026-11-28';
    const getItem = vi.fn().mockReturnValue(null);
    const setItem = vi.fn(() => {
      throw new Error('storage full');
    });
    const removeItem = vi.fn();
    vi.stubGlobal('window', { sessionStorage: { getItem, setItem, removeItem } });
    try {
      updateRestoredDraft(key, 'user', dose);
      expect(setItem).not.toHaveBeenCalled();
      expect(removeItem).not.toHaveBeenCalled();
      getItem.mockReturnValue(
        JSON.stringify({ v: 1, userId: 'user', savedAt: Date.now(), data: { ...dose, id: null } }),
      );
      updateRestoredDraft(key, 'user', dose);
      expect(setItem).toHaveBeenCalledOnce();
      expect(removeItem).toHaveBeenCalledWith(`runnote:session-draft:${key}`);
    } finally {
      vi.unstubAllGlobals();
    }
  });
  it('keeps unfinished input and the identity of a partially saved dose', () => {
    expect(parseDoseDraft(dose)).toEqual(dose);
    expect(parseDoseDraft({ ...dose, id: null })).toEqual({ ...dose, id: null });
    expect(parseMedicationDraft(form)).toEqual(form);
    expect(parseMedicationDraft({ ...form, id })).toEqual({ ...form, id });
  });
  it.each(['batch', 'count', 'restock'])('keeps the %s panel attached to its medicine', (kind) => {
    expect(parseMedicationDraft({ ...panel, kind })).toEqual({ ...panel, kind });
  });
  it('rebuilds just the known fields instead of keeping arbitrary stored properties', () => {
    expect(parseDoseDraft({ ...dose, extra: 'discard' })).toStrictEqual(dose);
    expect(parseMedicationDraft({ ...form, extra: 'discard' })).toStrictEqual(form);
    expect(parseMedicationDraft({ ...panel, extra: 'discard' })).toStrictEqual(panel);
  });
  it('bounds lists and strings while preserving partial numbers and full-length Unicode input', () => {
    const effects = Array.from({ length: 50 }, (_, i) => String(i));
    const full = { ...dose, name: '🌱'.repeat(80), effects, note: '字'.repeat(500) };
    expect(parseDoseDraft(full)).toEqual(full);
    expect(parseDoseDraft({ ...dose, effects: [...effects, 'extra'] })).toBeNull();
    expect(parseDoseDraft({ ...dose, note: '字'.repeat(501) })).toBeNull();
    expect(parseDoseDraft({ ...dose, effects: ['字'.repeat(41)] })).toBeNull();
    expect(parseMedicationDraft({ ...form, effects: effects.slice(0, 21) })).toBeNull();
    expect(parseMedicationDraft({ ...form, name: '字'.repeat(81) })).toBeNull();
    expect(parseMedicationDraft({ ...form, strength: '1'.repeat(1000) })).toBeNull();
    expect(parseMedicationDraft({ ...panel, times: ['1'.repeat(1000)] })).toBeNull();
    expect(parseMedicationDraft({ ...panel, note: '字'.repeat(501) })).toBeNull();
  });
  it('rejects invalid IDs, incompatible shapes and malformed controls before rendering', () => {
    for (const value of [null, [], form, { ...dose, id: '../' }, { ...dose, other: 3 }, { ...dose, effects: [null] }]) {
      expect(parseDoseDraft(value)).toBeNull();
    }
    for (const value of [
      null,
      [],
      dose,
      { ...form, regimen: 'other' },
      { ...form, effects: ['x', 'x'] },
      { ...panel, kind: 'unknown' },
      { ...panel, id: null },
      { ...panel, times: [3] },
    ]) {
      expect(parseMedicationDraft(value)).toBeNull();
    }
  });
});
