import { describe, expect, it } from 'vitest';
import {
  parseDoseDraft,
  parseMedicationDraft,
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
  it('keeps unfinished input and the identity of a partially saved dose', () => {
    expect(parseDoseDraft(dose)).toEqual(dose);
    expect(parseDoseDraft({ ...dose, id: null })).toEqual({ ...dose, id: null });
    expect(parseMedicationDraft(form)).toEqual(form);
    expect(parseMedicationDraft({ ...form, id })).toEqual({ ...form, id });
  });
  it.each(['batch', 'count', 'restock'])('keeps the %s panel attached to its medicine', (kind) => {
    expect(parseMedicationDraft({ ...panel, kind })).toEqual({ ...panel, kind });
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
