import { afterEach, describe, expect, it, vi } from 'vitest';
import {
  durationLabel,
  exerciseSuggestions,
  getWorkout,
  listTemplates,
  listWorkouts,
  previousSession,
  setLabel,
  StrengthError,
  templateFromWorkout,
  volumeLabel,
  weightLabel,
} from '../../src/lib/api/strength.ts';
import { isProtected } from '../../src/lib/api/auth.ts';
import { dayLabel, fullDayLabel, monthBounds } from '../../src/lib/components/strength/format.ts';

const id = '56789012-3456-4789-8abc-def012345601';
const exerciseId = '56789012-3456-4789-8abc-def012345602';
const workout = {
  id,
  title: '背部日',
  workout_date: '2026-11-20',
  timezone: 'Asia/Shanghai',
  started_at: null,
  ended_at: null,
  perceived_effort: 7,
  exercise_count: 1,
  working_set_count: 1,
  volume_kg: '540.00',
  exercise_names: ['坐姿划船'],
  created_at: '2026-11-20T12:00:00Z',
  updated_at: '2026-11-20T12:00:00Z',
  notes: '',
  exercises: [
    {
      exercise: { id: exerciseId, name: '坐姿划船', muscle_group: 'back', equipment: 'cable', measure: 'weight_reps' },
      sets: [
        {
          id: exerciseId.replace('02', '03'),
          set_index: 0,
          reps: 12,
          weight_kg: '45.00',
          duration_seconds: null,
          rpe: null,
          is_warmup: false,
          volume_kg: '540.00',
          estimated_1rm_kg: '63.0',
        },
      ],
      working_set_count: 1,
      volume_kg: '540.00',
      best_e1rm_kg: '63.0',
      new_records: ['max_weight_kg'],
    },
  ],
};

function respond(data: unknown, status = 200) {
  vi.stubGlobal(
    'fetch',
    vi.fn(async () => new Response(JSON.stringify({ data, error: null }), { status })),
  );
}

afterEach(() => vi.unstubAllGlobals());

describe('strength API client', () => {
  it('rebuilds a valid workout from the response', async () => {
    respond({ ...workout, user_id: 'not-forwarded' });
    const value = await getWorkout(id);
    expect(value).toEqual(workout);
    expect('user_id' in value).toBe(false);
  });

  it('rejects malformed values and unknown record kinds', async () => {
    for (const broken of [
      { ...workout, volume_kg: 540 },
      { ...workout, perceived_effort: 11 },
      { ...workout, workout_date: '2026/11/20' },
      { ...workout, exercises: [{ ...workout.exercises[0], new_records: ['fastest'] }] },
      {
        ...workout,
        exercises: [{ ...workout.exercises[0], exercise: { ...workout.exercises[0].exercise, measure: 'km' } }],
      },
    ]) {
      respond(broken);
      await expect(getWorkout(id)).rejects.toMatchObject({ code: 'INVALID_RESPONSE' });
    }
  });

  it('never requests a malformed id and maps 401 to an expired session', async () => {
    await expect(getWorkout('../me')).rejects.toBeInstanceOf(StrengthError);
    respond(null, 401);
    await expect(listWorkouts()).rejects.toMatchObject({ status: 401, message: '登录已过期，请重新登录' });
  });

  it('checks list paging against the request', async () => {
    respond({ items: [], total: 0, limit: 20, offset: 0 });
    expect(await listWorkouts()).toEqual({ items: [], total: 0, limit: 20, offset: 0 });
    respond({ items: [], total: 0, limit: 50, offset: 0 });
    await expect(listWorkouts()).rejects.toMatchObject({ code: 'INVALID_RESPONSE' });
  });

  it('reads the last session of an exercise, skipping the workout being edited', async () => {
    const session = (workoutId: string, date: string) => ({
      workout_id: workoutId,
      workout_date: date,
      sets: workout.exercises[0].sets,
      volume_kg: '540.00',
      best_e1rm_kg: '63.0',
    });
    const other = id.replace('01', '09');
    const history = {
      exercise: workout.exercises[0].exercise,
      records: {},
      sessions: [session(id, '2026-11-20'), session(other, '2026-11-13')],
    };
    respond(history);
    expect(await previousSession(exerciseId)).toMatchObject({ workout_date: '2026-11-20' });
    respond(history);
    expect(await previousSession(exerciseId, id)).toMatchObject({ workout_date: '2026-11-13' });
    respond({ ...history, sessions: [session(id, '2026-11-20')] });
    expect(await previousSession(exerciseId, id)).toBeNull();
    respond({ ...history, sessions: [{ ...session(other, '2026-11-13'), workout_date: '11/13' }] });
    await expect(previousSession(exerciseId)).rejects.toMatchObject({ code: 'INVALID_RESPONSE' });
    await expect(previousSession('../me')).rejects.toBeInstanceOf(StrengthError);
  });

  it('reads templates field by field and builds one from a saved workout', async () => {
    const template = {
      id: id.replace('01', '07'),
      name: '背部日',
      exercises: [
        {
          exercise: workout.exercises[0].exercise,
          sets: [{ set_index: 0, reps: 12, weight_kg: '45.00', duration_seconds: null, is_warmup: false }],
        },
      ],
      created_at: '2026-11-20T12:00:00Z',
      updated_at: '2026-11-20T12:00:00Z',
    };
    respond({ items: [template], total: 1, limit: 50, offset: 0 });
    expect(await listTemplates()).toEqual([template]);
    respond({
      items: [{ ...template, exercises: [{ ...template.exercises[0], sets: [] }] }],
      total: 1,
      limit: 50,
      offset: 0,
    });
    await expect(listTemplates()).rejects.toMatchObject({ code: 'INVALID_RESPONSE' });
    respond({ items: [{ ...template, exercises: [] }], total: 1, limit: 50, offset: 0 });
    await expect(listTemplates()).rejects.toMatchObject({ code: 'INVALID_RESPONSE' });
    respond({ items: [{ ...template, name: ' ' }], total: 1, limit: 50, offset: 0 });
    await expect(listTemplates()).rejects.toMatchObject({ code: 'INVALID_RESPONSE' });

    expect(templateFromWorkout('拉', workout as never)).toEqual({
      name: '拉',
      exercises: [
        { exercise_id: exerciseId, sets: [{ reps: 12, weight_kg: 45, duration_seconds: null, is_warmup: false }] },
      ],
    });
  });

  it('accepts full built-in suggestion lists and slices astral emoji queries safely', async () => {
    const many = Array.from({ length: 44 }, (_, index) => ({
      exercise_id: null,
      name: `动作${index + 1}`,
      muscle_group: 'other',
      equipment: 'other',
      measure: 'weight_reps',
    }));
    respond(many);
    expect(await exerciseSuggestions('')).toHaveLength(44);

    respond([]);
    // 31 astral emoji characters = 62 UTF-16 code units; UTF-16 slice(0, 60) would split a surrogate.
    const emojiQuery = '💪'.repeat(31);
    await expect(exerciseSuggestions(emojiQuery)).resolves.toEqual([]);
  });

  it('marks strength and ai memory root routes as protected', () => {
    expect(isProtected('/activities/strength')).toBe(true);
    expect(isProtected('/activities/strength/new')).toBe(true);
    expect(isProtected('/ai/memory')).toBe(true);
  });
});

describe('strength labels', () => {
  it('writes sets the way people note them down', () => {
    expect(setLabel({ reps: 12, weight_kg: '45.00', duration_seconds: null })).toBe('45 kg × 12');
    expect(setLabel({ reps: 8, weight_kg: '42.50', duration_seconds: null })).toBe('42.5 kg × 8');
    expect(setLabel({ reps: 20, weight_kg: null, duration_seconds: null })).toBe('20 次');
    expect(setLabel({ reps: 20, weight_kg: '0.00', duration_seconds: null })).toBe('20 次');
    expect(setLabel({ reps: null, weight_kg: null, duration_seconds: 90 })).toBe('1:30');
    expect(setLabel({ reps: null, weight_kg: '10.00', duration_seconds: 45 })).toBe('10 kg · 45 秒');
    expect(durationLabel(600)).toBe('10:00');
    expect(weightLabel('63.0')).toBe('63');
    expect(volumeLabel('1040.00')).toBe('1,040');
  });

  it('formats calendar dates without time-zone shifts', () => {
    expect(dayLabel('2026-12-14')).toBe('12.14 周一');
    expect(fullDayLabel('2026-11-20')).toBe('2026.11.20 周五');
    expect(monthBounds(new Date(2024, 1, 10))).toEqual({ start: '2024-02-01', end: '2024-02-29' });
  });
});
