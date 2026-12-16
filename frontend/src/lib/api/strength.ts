import { ActivityError, calendarDate, request } from './activities.ts';
import type {
  ExerciseEntryInput,
  ExerciseRef,
  ExerciseSuggestion,
  SetView,
  StrengthSummary,
  TemplateInput,
  TemplateView,
  WorkoutExerciseView,
  WorkoutInput,
  WorkoutList,
  WorkoutPatch,
  WorkoutSummary,
  WorkoutView,
} from './generated/api.ts';

export type {
  ExerciseEntryInput,
  ExerciseRef,
  ExerciseSuggestion,
  SetView,
  StrengthSummary,
  TemplateInput,
  TemplateView,
  WorkoutExerciseView,
  WorkoutInput,
  WorkoutList,
  WorkoutPatch,
  WorkoutSummary,
  WorkoutView,
};
export type Measure = ExerciseRef['measure'];
export type MuscleGroup = ExerciseRef['muscle_group'];
export type RecordKind = WorkoutExerciseView['new_records'][number];

export class StrengthError extends Error {
  constructor(
    message: string,
    public status: number,
    public code: string,
  ) {
    super(message);
  }
}

const MUSCLE_GROUPS = ['chest', 'back', 'shoulders', 'arms', 'legs', 'glutes', 'core', 'full_body', 'cardio', 'other'];
const EQUIPMENT = ['barbell', 'dumbbell', 'machine', 'cable', 'bodyweight', 'kettlebell', 'band', 'other'];
const MEASURES = ['weight_reps', 'reps', 'duration'];
const RECORDS = ['max_weight_kg', 'best_e1rm_kg', 'best_set_volume_kg', 'max_reps', 'max_duration_seconds'];

export const muscleGroupLabels: Record<MuscleGroup, string> = {
  chest: '胸',
  back: '背',
  shoulders: '肩',
  arms: '手臂',
  legs: '腿',
  glutes: '臀',
  core: '核心',
  full_body: '全身',
  cardio: '有氧',
  other: '其他',
};
export const recordLabels: Record<RecordKind, string> = {
  max_weight_kg: '最大重量',
  best_e1rm_kg: '估算 1RM',
  best_set_volume_kg: '单组训练量',
  max_reps: '最多次数',
  max_duration_seconds: '最长时长',
};

export const isStrengthId = (value: unknown): value is string =>
  typeof value === 'string' && /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i.test(value);
const object = (value: unknown): value is Record<string, unknown> =>
  !!value && typeof value === 'object' && !Array.isArray(value);
const text = (value: unknown, max: number): value is string =>
  typeof value === 'string' && [...value].length <= max && !!value.trim();
const count = (value: unknown, max = Number.MAX_SAFE_INTEGER): value is number =>
  typeof value === 'number' && Number.isSafeInteger(value) && value >= 0 && value <= max;
const nullableCount = (value: unknown, max: number): value is number | null => value === null || count(value, max);
const decimal = (value: unknown): value is string =>
  typeof value === 'string' && /^\d{1,12}(?:\.\d{1,2})?$/.test(value);
const nullableDecimal = (value: unknown): value is string | null => value === null || decimal(value);
const timestamp = (value: unknown): value is string =>
  typeof value === 'string' && /T.*(?:Z|[+-]\d{2}:\d{2})$/.test(value) && Number.isFinite(Date.parse(value));
const nullableTimestamp = (value: unknown): value is string | null => value === null || timestamp(value);
const oneOf = (value: unknown, options: string[]): boolean => typeof value === 'string' && options.includes(value);

function invalid(): never {
  throw new StrengthError('训练服务返回了无效响应，请刷新重试', 502, 'INVALID_RESPONSE');
}

function identifier(value: string): string {
  if (!isStrengthId(value)) throw new StrengthError('训练记录不存在', 404, 'RESOURCE_NOT_FOUND');
  return value;
}

function parseRef(value: unknown): ExerciseRef {
  if (
    !object(value) ||
    !isStrengthId(value.id) ||
    !text(value.name, 60) ||
    !oneOf(value.muscle_group, MUSCLE_GROUPS) ||
    !oneOf(value.equipment, EQUIPMENT) ||
    !oneOf(value.measure, MEASURES)
  )
    invalid();
  return {
    id: value.id,
    name: value.name,
    muscle_group: value.muscle_group as MuscleGroup,
    equipment: value.equipment as ExerciseRef['equipment'],
    measure: value.measure as Measure,
  };
}

function parseSet(value: unknown): SetView {
  if (!object(value)) invalid();
  const { id, set_index, reps, weight_kg, duration_seconds, rpe, is_warmup, volume_kg, estimated_1rm_kg } = value;
  if (
    !isStrengthId(id) ||
    !count(set_index, 99) ||
    !nullableCount(reps, 1000) ||
    !nullableDecimal(weight_kg) ||
    !nullableCount(duration_seconds, 86400) ||
    !nullableDecimal(rpe) ||
    typeof is_warmup !== 'boolean' ||
    !decimal(volume_kg) ||
    !nullableDecimal(estimated_1rm_kg)
  )
    invalid();
  return { id, set_index, reps, weight_kg, duration_seconds, rpe, is_warmup, volume_kg, estimated_1rm_kg };
}

function parseEntry(value: unknown): WorkoutExerciseView {
  if (!object(value)) invalid();
  const { sets, working_set_count, volume_kg, best_e1rm_kg, new_records } = value;
  if (
    !Array.isArray(sets) ||
    !count(working_set_count, 99) ||
    !decimal(volume_kg) ||
    !nullableDecimal(best_e1rm_kg) ||
    !Array.isArray(new_records) ||
    new_records.some((kind) => !oneOf(kind, RECORDS))
  )
    invalid();
  return {
    exercise: parseRef(value.exercise),
    sets: sets.map(parseSet),
    working_set_count,
    volume_kg,
    best_e1rm_kg,
    new_records: new_records as RecordKind[],
  };
}

function parseSummary(value: unknown): WorkoutSummary {
  if (!object(value)) invalid();
  const {
    id,
    title,
    workout_date,
    timezone,
    started_at,
    ended_at,
    perceived_effort,
    exercise_count,
    working_set_count,
    volume_kg,
    exercise_names,
    created_at,
    updated_at,
  } = value;
  if (
    !isStrengthId(id) ||
    !text(title, 120) ||
    !calendarDate(workout_date) ||
    !text(timezone, 64) ||
    !nullableTimestamp(started_at) ||
    !nullableTimestamp(ended_at) ||
    !(perceived_effort === null || (count(perceived_effort, 10) && perceived_effort >= 1)) ||
    !count(exercise_count, 30) ||
    !count(working_set_count, 200) ||
    !decimal(volume_kg) ||
    !Array.isArray(exercise_names) ||
    exercise_names.length > 6 ||
    exercise_names.some((name) => !text(name, 60)) ||
    !timestamp(created_at) ||
    !timestamp(updated_at)
  )
    invalid();
  return {
    id,
    title,
    workout_date,
    timezone,
    started_at,
    ended_at,
    perceived_effort,
    exercise_count,
    working_set_count,
    volume_kg,
    exercise_names: exercise_names as string[],
    created_at,
    updated_at,
  };
}

function parseWorkout(value: unknown): WorkoutView {
  if (!object(value) || typeof value.notes !== 'string' || [...value.notes].length > 5000) invalid();
  if (!Array.isArray(value.exercises) || value.exercises.length > 30) invalid();
  return { ...parseSummary(value), notes: value.notes, exercises: value.exercises.map(parseEntry) };
}

function parseSuggestion(value: unknown): ExerciseSuggestion {
  if (
    !object(value) ||
    !(value.exercise_id === null || isStrengthId(value.exercise_id)) ||
    !text(value.name, 60) ||
    !oneOf(value.muscle_group, MUSCLE_GROUPS) ||
    !oneOf(value.equipment, EQUIPMENT) ||
    !oneOf(value.measure, MEASURES)
  )
    invalid();
  return {
    exercise_id: value.exercise_id,
    name: value.name,
    muscle_group: value.muscle_group as MuscleGroup,
    equipment: value.equipment as ExerciseRef['equipment'],
    measure: value.measure as Measure,
  };
}

function parseStrengthSummary(value: unknown): StrengthSummary {
  if (!object(value)) invalid();
  const { start, end, workout_count, working_set_count, volume_kg, muscle_groups, exercises, weeks } = value;
  if (
    !calendarDate(start) ||
    !calendarDate(end) ||
    !count(workout_count) ||
    !count(working_set_count) ||
    !decimal(volume_kg) ||
    !Array.isArray(muscle_groups) ||
    !Array.isArray(exercises) ||
    !Array.isArray(weeks)
  )
    invalid();
  return {
    start,
    end,
    workout_count,
    working_set_count,
    volume_kg,
    muscle_groups: muscle_groups.map((item) => {
      if (
        !object(item) ||
        !oneOf(item.muscle_group, MUSCLE_GROUPS) ||
        !count(item.working_set_count) ||
        !decimal(item.volume_kg)
      )
        invalid();
      return {
        muscle_group: item.muscle_group as MuscleGroup,
        working_set_count: item.working_set_count,
        volume_kg: item.volume_kg,
      };
    }),
    exercises: exercises.map((item) => {
      if (
        !object(item) ||
        !count(item.workout_count) ||
        !count(item.working_set_count) ||
        !decimal(item.volume_kg) ||
        !nullableDecimal(item.best_e1rm_kg)
      )
        invalid();
      return {
        exercise: parseRef(item.exercise),
        workout_count: item.workout_count,
        working_set_count: item.working_set_count,
        volume_kg: item.volume_kg,
        best_e1rm_kg: item.best_e1rm_kg,
      };
    }),
    weeks: weeks.map((item) => {
      if (
        !object(item) ||
        !calendarDate(item.week_start) ||
        !count(item.workout_count) ||
        !count(item.working_set_count) ||
        !decimal(item.volume_kg)
      )
        invalid();
      return {
        week_start: item.week_start,
        workout_count: item.workout_count,
        working_set_count: item.working_set_count,
        volume_kg: item.volume_kg,
      };
    }),
  };
}

async function read(path: string, init: RequestInit = {}): Promise<unknown> {
  try {
    return await request(path, init, fetch);
  } catch (error) {
    if (error instanceof ActivityError) throw new StrengthError(error.message, error.status, error.code);
    throw error;
  }
}

async function write(path: string, method: string, body?: unknown, extra: Record<string, string> = {}) {
  const csrf = await read('/api/v1/auth/csrf');
  if (!object(csrf) || typeof csrf.csrf_token !== 'string' || !csrf.csrf_token) invalid();
  return read(path, {
    method,
    headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf.csrf_token, ...extra },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
}

export async function listWorkouts(offset = 0, limit = 20): Promise<WorkoutList> {
  const value = await read(`/api/v1/me/strength/workouts?limit=${limit}&offset=${offset}`);
  if (
    !object(value) ||
    !Array.isArray(value.items) ||
    !count(value.total) ||
    value.limit !== limit ||
    value.offset !== offset ||
    value.items.length > limit
  )
    invalid();
  return { items: value.items.map(parseSummary), total: value.total, limit, offset };
}

export async function getWorkout(id: string): Promise<WorkoutView> {
  return parseWorkout(await read(`/api/v1/me/strength/workouts/${identifier(id)}`));
}

/** `requestKey` makes a retried save after a lost response land once instead of twice. */
export async function createWorkout(body: WorkoutInput, requestKey: string): Promise<WorkoutView> {
  return parseWorkout(await write(`/api/v1/me/strength/workouts`, 'POST', body, { 'Idempotency-Key': requestKey }));
}

export async function updateWorkout(id: string, body: WorkoutPatch): Promise<WorkoutView> {
  return parseWorkout(await write(`/api/v1/me/strength/workouts/${identifier(id)}`, 'PATCH', body));
}

export async function replaceSets(id: string, exercises: ExerciseEntryInput[]): Promise<WorkoutView> {
  return parseWorkout(await write(`/api/v1/me/strength/workouts/${identifier(id)}/sets`, 'PUT', { exercises }));
}

export async function deleteWorkout(id: string): Promise<void> {
  const value = await write(`/api/v1/me/strength/workouts/${identifier(id)}`, 'DELETE');
  if (!object(value) || value.deleted !== true) invalid();
}

export async function exerciseSuggestions(q = ''): Promise<ExerciseSuggestion[]> {
  const safeQuery = [...q].slice(0, 60).join('');
  const value = await read(`/api/v1/me/strength/exercises/suggestions?q=${encodeURIComponent(safeQuery)}`);
  if (!Array.isArray(value) || value.length > 100) invalid();
  return value.map(parseSuggestion);
}

export interface PreviousSession {
  workout_date: string;
  sets: SetView[];
}

/**
 * The most recent session of a library exercise other than `excludeWorkout` (the workout being edited), or null
 * when there is none. The entry form offers it as "上次" so a routine can be repeated with one tap.
 */
export async function previousSession(exerciseId: string, excludeWorkout: string | null = null) {
  const value = await read(`/api/v1/me/strength/exercises/${identifier(exerciseId)}/history?limit=2`);
  if (!object(value) || !Array.isArray(value.sessions) || value.sessions.length > 2) invalid();
  for (const session of value.sessions) {
    if (!object(session) || !isStrengthId(session.workout_id) || !calendarDate(session.workout_date)) invalid();
    if (!Array.isArray(session.sets) || session.sets.length > 200) invalid();
    if (session.workout_id === excludeWorkout) continue;
    return { workout_date: session.workout_date, sets: session.sets.map(parseSet) } satisfies PreviousSession;
  }
  return null;
}

function parseTemplate(value: unknown): TemplateView {
  if (
    !object(value) ||
    !isStrengthId(value.id) ||
    !text(value.name, 60) ||
    !Array.isArray(value.exercises) ||
    !value.exercises.length ||
    value.exercises.length > 30 ||
    !timestamp(value.created_at) ||
    !timestamp(value.updated_at)
  )
    invalid();
  return {
    id: value.id,
    name: value.name,
    exercises: value.exercises.map((entry) => {
      if (!object(entry) || !Array.isArray(entry.sets) || !entry.sets.length || entry.sets.length > 30) invalid();
      return {
        exercise: parseRef(entry.exercise),
        sets: entry.sets.map((item) => {
          if (!object(item)) invalid();
          const { set_index, reps, weight_kg, duration_seconds, is_warmup } = item;
          if (
            !count(set_index, 99) ||
            !nullableCount(reps, 1000) ||
            !nullableDecimal(weight_kg) ||
            !nullableCount(duration_seconds, 86400) ||
            typeof is_warmup !== 'boolean'
          )
            invalid();
          return { set_index, reps, weight_kg, duration_seconds, is_warmup };
        }),
      };
    }),
    created_at: value.created_at,
    updated_at: value.updated_at,
  };
}

/** Every template of the account (at most 50 by the server's limit), sorted by name. */
export async function listTemplates(): Promise<TemplateView[]> {
  const value = await read('/api/v1/me/strength/templates?limit=50&offset=0');
  if (
    !object(value) ||
    !Array.isArray(value.items) ||
    !count(value.total) ||
    value.limit !== 50 ||
    value.offset !== 0 ||
    value.items.length > 50
  )
    invalid();
  return value.items.map(parseTemplate);
}

export async function createTemplate(body: TemplateInput): Promise<TemplateView> {
  return parseTemplate(await write('/api/v1/me/strength/templates', 'POST', body));
}

export async function replaceTemplate(id: string, body: TemplateInput): Promise<TemplateView> {
  return parseTemplate(await write(`/api/v1/me/strength/templates/${identifier(id)}`, 'PUT', body));
}

export async function deleteTemplate(id: string): Promise<void> {
  const value = await write(`/api/v1/me/strength/templates/${identifier(id)}`, 'DELETE');
  if (!object(value) || value.deleted !== true) invalid();
}

/** A saved workout as a template body: its exercises by id and every set's measurements (RPE is not planned). */
export function templateFromWorkout(name: string, workout: WorkoutView): TemplateInput {
  return {
    name,
    exercises: workout.exercises.map((entry) => ({
      exercise_id: entry.exercise.id,
      sets: entry.sets.map((item) => ({
        reps: item.reps,
        weight_kg: item.weight_kg === null ? null : Number(item.weight_kg),
        duration_seconds: item.duration_seconds,
        is_warmup: item.is_warmup,
      })),
    })),
  };
}

export async function strengthSummary(start: string, end: string): Promise<StrengthSummary> {
  if (!calendarDate(start) || !calendarDate(end)) invalid();
  return parseStrengthSummary(await read(`/api/v1/me/strength/summary?from=${start}&to=${end}`));
}

const kg = new Intl.NumberFormat('zh-CN', { maximumFractionDigits: 2 });
/** "45" for 45.00, "42.5" for 42.50: trailing zeros carry no information for a weight. */
export const weightLabel = (value: string) => kg.format(Number(value));
export const volumeLabel = (value: string) =>
  new Intl.NumberFormat('zh-CN', { maximumFractionDigits: 0 }).format(Math.round(Number(value)));
export function durationLabel(seconds: number): string {
  const minutes = Math.floor(seconds / 60);
  const rest = seconds % 60;
  return minutes ? `${minutes}:${String(rest).padStart(2, '0')}` : `${rest} 秒`;
}
/** One set as people write it down: 45 kg × 12, 20 次, 1:00. */
export function setLabel(item: Pick<SetView, 'reps' | 'weight_kg' | 'duration_seconds'>): string {
  if (item.duration_seconds !== null) {
    const time = durationLabel(item.duration_seconds);
    return item.weight_kg && Number(item.weight_kg) > 0 ? `${weightLabel(item.weight_kg)} kg · ${time}` : time;
  }
  if (item.weight_kg !== null && Number(item.weight_kg) > 0) return `${weightLabel(item.weight_kg)} kg × ${item.reps}`;
  return `${item.reps} 次`;
}
