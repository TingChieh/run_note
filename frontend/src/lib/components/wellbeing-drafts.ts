import { clearSessionDraft, hasSessionDraft, saveSessionDraft } from '#lib/session-draft.ts';
import type { Regimen } from '#lib/api/wellbeing.ts';

export type DoseForm = {
  id: string | null;
  medicationId: string | null;
  name: string;
  pills: string;
  custom: boolean;
  /** Recorded as an amount and unit instead of a pill count. */
  byAmount: boolean;
  amount: string;
  amountUnit: string;
  /** A failed side-effect write left the day unread: read it before writing again. */
  stale: boolean;
  time: string;
  regimen: Regimen;
  note: string;
  effects: string[];
  other: string;
};
export type Form = {
  id: string | null;
  name: string;
  countUnit: string;
  box: string;
  strength: string;
  strengthUnit: string;
  usual: string;
  regimen: Regimen;
  boxes: string;
  loose: string;
  effects: string[];
  effectText: string;
};
export type Panel = {
  id: string;
  kind: 'restock' | 'count' | 'batch';
  boxes: string;
  pills: string;
  start: string;
  end: string;
  times: string[];
  perDose: string;
  note: string;
};

// Once the create succeeded, even a reload during the next write must not replay it.
// Never start persisting an ordinary edit, and discard a stale create if storage is full.
export function updateRestoredDraft(key: string, userId: string | undefined, next: DoseForm | Panel) {
  if (hasSessionDraft(key, userId) && !saveSessionDraft(key, userId, next)) clearSessionDraft(key);
}

// Incomplete input is intentional. Check the shape here and leave submit-time validation to the form.
const record = (value: unknown): value is Record<string, unknown> =>
  !!value && typeof value === 'object' && !Array.isArray(value);
const validId = (value: unknown): value is string =>
  typeof value === 'string' && /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i.test(value);
const text = (value: unknown, max: number): value is string =>
  typeof value === 'string' && value.length <= max * 2 && [...value].length <= max;
const numericInput = (value: unknown) => text(value, 32);
const validEffects = (value: unknown, max: number): value is string[] =>
  Array.isArray(value) &&
  value.length <= max &&
  value.every((item) => text(item, 40)) &&
  new Set(value).size === value.length;
const validRegimen = (value: unknown) => value === 'scheduled' || value === 'as_needed';

export function parseDoseDraft(value: unknown): DoseForm | null {
  if (!record(value)) return null;
  const {
    id,
    medicationId,
    name,
    pills,
    custom,
    byAmount,
    amount,
    amountUnit,
    stale,
    time,
    regimen,
    note,
    effects,
    other,
  } = value;
  if (
    (id !== null && !validId(id)) ||
    (medicationId !== null && !validId(medicationId)) ||
    !text(name, 80) ||
    !numericInput(pills) ||
    !numericInput(amount) ||
    !text(amountUnit, 16) ||
    typeof custom !== 'boolean' ||
    typeof byAmount !== 'boolean' ||
    typeof stale !== 'boolean' ||
    !text(time, 5) ||
    !validRegimen(regimen) ||
    !text(note, 500) ||
    !validEffects(effects, 50) ||
    !text(other, 40)
  )
    return null;
  return {
    id,
    medicationId,
    name,
    pills,
    custom,
    byAmount,
    amount,
    amountUnit,
    stale,
    time,
    regimen,
    note,
    effects: [...effects],
    other,
  };
}

export function parseMedicationDraft(value: unknown): Form | Panel | null {
  if (!record(value)) return null;
  const { id, boxes } = value;
  if (!numericInput(boxes)) return null;
  if ('kind' in value) {
    const { kind, pills, start, end, times, perDose, note } = value;
    if (
      !validId(id) ||
      (kind !== 'restock' && kind !== 'count' && kind !== 'batch') ||
      !numericInput(pills) ||
      !text(start, 10) ||
      !text(end, 10) ||
      !Array.isArray(times) ||
      times.length < 1 ||
      times.length > 6 ||
      !times.every((t) => text(t, 5)) ||
      !numericInput(perDose) ||
      !text(note, 500)
    )
      return null;
    return { id, kind, boxes, pills, start, end, times: [...times], perDose, note };
  }
  const { name, countUnit, box, strength, strengthUnit, usual, regimen, loose, effects, effectText } = value;
  if (
    (id !== null && !validId(id)) ||
    !text(name, 80) ||
    !text(countUnit, 8) ||
    !numericInput(box) ||
    !numericInput(strength) ||
    !text(strengthUnit, 16) ||
    !numericInput(usual) ||
    !validRegimen(regimen) ||
    !numericInput(loose) ||
    !validEffects(effects, 20) ||
    !text(effectText, 40)
  )
    return null;
  return {
    id,
    name,
    countUnit,
    box,
    strength,
    strengthUnit,
    usual,
    regimen,
    boxes,
    loose,
    effects: [...effects],
    effectText,
  };
}
