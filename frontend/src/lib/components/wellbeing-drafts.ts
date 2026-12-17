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

// Incomplete input is intentional. Check the shape here and leave submit-time validation to the form.
const record = (value: unknown): value is Record<string, unknown> =>
  !!value && typeof value === 'object' && !Array.isArray(value);
const id = (value: unknown) =>
  typeof value === 'string' && /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i.test(value);
const text = (value: unknown) => typeof value === 'string';
const effects = (value: unknown): value is string[] =>
  Array.isArray(value) && value.every(text) && new Set(value).size === value.length;
const regimen = (value: unknown) => value === 'scheduled' || value === 'as_needed';

function isDose(v: Record<string, unknown>): v is DoseForm {
  return (
    (v.id === null || id(v.id)) &&
    (v.medicationId === null || id(v.medicationId)) &&
    [v.name, v.pills, v.amount, v.amountUnit, v.time, v.note, v.other].every(text) &&
    typeof v.custom === 'boolean' &&
    typeof v.byAmount === 'boolean' &&
    typeof v.stale === 'boolean' &&
    regimen(v.regimen) &&
    effects(v.effects)
  );
}

export function parseDoseDraft(value: unknown): DoseForm | null {
  return record(value) && isDose(value) ? value : null;
}

function isForm(v: Record<string, unknown>): v is Form {
  return (
    (v.id === null || id(v.id)) &&
    regimen(v.regimen) &&
    effects(v.effects) &&
    v.effects.length <= 20 &&
    [v.name, v.countUnit, v.box, v.strength, v.strengthUnit, v.usual, v.boxes, v.loose, v.effectText].every(text)
  );
}

function isPanel(v: Record<string, unknown>): v is Panel {
  return (
    id(v.id) &&
    (v.kind === 'restock' || v.kind === 'count' || v.kind === 'batch') &&
    [v.boxes, v.pills, v.start, v.end, v.perDose, v.note].every(text) &&
    Array.isArray(v.times) &&
    v.times.length >= 1 &&
    v.times.length <= 6 &&
    v.times.every(text)
  );
}

export function parseMedicationDraft(value: unknown): Form | Panel | null {
  if (!record(value)) return null;
  if ('kind' in value) return isPanel(value) ? value : null;
  return isForm(value) ? value : null;
}
