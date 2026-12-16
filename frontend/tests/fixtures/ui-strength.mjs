// Synthetic, in-memory strength-training log for the browser UI suite. Metrics follow the backend
// rules closely enough for the pages (volume excludes warm-ups; Epley 1RM for 1-12 reps); records
// are not computed here.
import { randomUUID } from 'node:crypto';

const moment = '2026-11-20T12:00:00Z';
const CATALOG = [
  { name: '坐姿划船', muscle_group: 'back', equipment: 'cable', measure: 'weight_reps' },
  { name: '杠铃深蹲', muscle_group: 'legs', equipment: 'barbell', measure: 'weight_reps' },
  { name: '俯卧撑', muscle_group: 'chest', equipment: 'bodyweight', measure: 'reps' },
  { name: '平板支撑', muscle_group: 'core', equipment: 'bodyweight', measure: 'duration' },
];
export const sampleWorkout = '56789012-3456-4789-8abc-def012345601';

/** @param {string} ownerId */
export function createStrength(ownerId) {
  /** @type {Map<string, any>} */
  const exercises = new Map();
  /** @type {Map<string, any>} */
  const workouts = new Map();
  /** @type {Map<string, any>} */
  const templates = new Map();

  /** @param {string} owner @param {any} entry */
  function resolve(owner, entry) {
    if (entry.exercise_id) {
      const found = exercises.get(entry.exercise_id);
      return found?.userId === owner ? found : null;
    }
    const name = entry.name.trim();
    for (const item of exercises.values())
      if (item.userId === owner && item.name.toLowerCase() === name.toLowerCase()) return item;
    const preset = CATALOG.find((item) => item.name === name);
    const row = {
      id: randomUUID(),
      userId: owner,
      name,
      muscle_group: entry.muscle_group ?? preset?.muscle_group ?? 'other',
      equipment: entry.equipment ?? preset?.equipment ?? 'other',
      measure: entry.measure ?? preset?.measure ?? 'weight_reps',
    };
    exercises.set(row.id, row);
    return row;
  }

  /** @param {string} owner @param {any[]} entries */
  function buildSets(owner, entries) {
    const sets = [];
    for (const [order, entry] of entries.entries()) {
      const exercise = resolve(owner, entry);
      if (!exercise) return { status: 404, message: '动作不存在' };
      for (const [index, item] of entry.sets.entries()) {
        const bad =
          (exercise.measure !== 'duration' && item.reps == null) ||
          (exercise.measure === 'reps' && item.weight_kg != null) ||
          (exercise.measure === 'duration' && item.duration_seconds == null);
        if (bad) return { status: 422, message: `第 ${order + 1} 个动作的第 ${index + 1} 组：数据与计量方式不符` };
        sets.push({
          id: randomUUID(),
          exercise_id: exercise.id,
          exercise_order: order,
          set_index: index,
          reps: item.reps ?? null,
          weight_kg: item.weight_kg == null ? null : Number(item.weight_kg).toFixed(2),
          duration_seconds: item.duration_seconds ?? null,
          rpe: item.rpe == null ? null : Number(item.rpe).toFixed(1),
          is_warmup: !!item.is_warmup,
        });
      }
    }
    return { sets };
  }

  /** @param {any} item */
  function volume(item) {
    return !item.is_warmup && item.reps && item.weight_kg ? item.reps * Number(item.weight_kg) : 0;
  }
  /** @param {any} item */
  function e1rm(item) {
    if (item.is_warmup || !item.reps || !item.weight_kg || item.reps > 12) return null;
    const weight = Number(item.weight_kg);
    return (item.reps === 1 ? weight : weight * (1 + item.reps / 30)).toFixed(1);
  }
  const ref = (/** @type {any} */ row) => ({
    id: row.id,
    name: row.name,
    muscle_group: row.muscle_group,
    equipment: row.equipment,
    measure: row.measure,
  });

  /** @param {any} row */
  function summary(row) {
    /** @type {string[]} */
    const names = [];
    for (const item of row.sets) {
      const name = exercises.get(item.exercise_id).name;
      if (!names.includes(name)) names.push(name);
    }
    const { userId, sets, notes, ...visible } = row;
    return {
      ...visible,
      exercise_count: new Set(sets.map((/** @type {any} */ item) => item.exercise_order)).size,
      working_set_count: sets.filter((/** @type {any} */ item) => !item.is_warmup).length,
      volume_kg: sets
        .reduce((/** @type {number} */ total, /** @type {any} */ item) => total + volume(item), 0)
        .toFixed(2),
      exercise_names: names.slice(0, 6),
    };
  }

  /** @param {any} row */
  function detail(row) {
    /** @type {Map<number, any[]>} */
    const groups = new Map();
    for (const item of row.sets) groups.set(item.exercise_order, [...(groups.get(item.exercise_order) ?? []), item]);
    return {
      ...summary(row),
      notes: row.notes,
      exercises: [...groups.entries()]
        .sort(([a], [b]) => a - b)
        .map(([, sets]) => {
          const best = sets.map(e1rm).filter(Boolean).map(Number);
          return {
            exercise: ref(exercises.get(sets[0].exercise_id)),
            sets: sets.map((/** @type {any} */ item) => {
              const { exercise_id, exercise_order, ...visible } = item;
              return { ...visible, volume_kg: volume(item).toFixed(2), estimated_1rm_kg: e1rm(item) };
            }),
            working_set_count: sets.filter((item) => !item.is_warmup).length,
            volume_kg: sets.reduce((total, item) => total + volume(item), 0).toFixed(2),
            best_e1rm_kg: best.length ? Math.max(...best).toFixed(1) : null,
            new_records: [],
          };
        }),
    };
  }

  /**
   * @param {string} owner @param {any} payload @param {string} [id]
   * @returns {{ row?: any, status?: number, message?: string }}
   */
  function create(owner, payload, id = randomUUID()) {
    const built = buildSets(owner, payload.exercises);
    if (!built.sets) return built;
    const row = {
      id,
      userId: owner,
      title: payload.title || '晚间力量训练',
      notes: payload.notes ?? '',
      workout_date: payload.workout_date ?? '2026-11-21',
      timezone: 'Asia/Shanghai',
      started_at: null,
      ended_at: null,
      perceived_effort: payload.perceived_effort ?? null,
      created_at: moment,
      updated_at: moment,
      sets: built.sets,
    };
    workouts.set(row.id, row);
    return { row };
  }

  /** @param {any} row */
  function templateView(row) {
    /** @type {Map<number, any[]>} */
    const groups = new Map();
    for (const item of row.sets) groups.set(item.exercise_order, [...(groups.get(item.exercise_order) ?? []), item]);
    return {
      id: row.id,
      name: row.name,
      exercises: [...groups.entries()]
        .sort(([a], [b]) => a - b)
        .map(([, sets]) => ({
          exercise: ref(exercises.get(sets[0].exercise_id)),
          sets: sets.map((/** @type {any} */ item) => ({
            set_index: item.set_index,
            reps: item.reps,
            weight_kg: item.weight_kg,
            duration_seconds: item.duration_seconds,
            is_warmup: item.is_warmup,
          })),
        })),
      created_at: moment,
      updated_at: moment,
    };
  }

  /**
   * @param {string} owner @param {any} payload @param {any} [row]
   * @returns {{ row?: any, status?: number, message?: string }}
   */
  function saveTemplate(owner, payload, row) {
    const name = String(payload.name ?? '').trim();
    const taken = [...templates.values()].some(
      (item) => item.userId === owner && item.id !== row?.id && item.name.toLowerCase() === name.toLowerCase(),
    );
    if (taken) return { status: 409, message: '已有同名训练模板' };
    const built = buildSets(owner, payload.exercises);
    if (!built.sets) return built;
    const saved = row ?? { id: randomUUID(), userId: owner };
    Object.assign(saved, { name, sets: built.sets });
    templates.set(saved.id, saved);
    return { row: saved };
  }

  function reset() {
    for (const [id, row] of templates) if (row.userId === ownerId) templates.delete(id);
    for (const [id, row] of workouts) if (row.userId === ownerId) workouts.delete(id);
    for (const [id, row] of exercises) if (row.userId === ownerId) exercises.delete(id);
    create(
      ownerId,
      {
        title: '背部日',
        workout_date: '2026-11-20',
        perceived_effort: 7,
        exercises: [
          {
            name: '坐姿划船',
            sets: [
              { reps: 12, weight_kg: 20, is_warmup: true },
              { reps: 12, weight_kg: 45 },
              { reps: 10, weight_kg: 50 },
            ],
          },
        ],
      },
      sampleWorkout,
    );
    saveTemplate(ownerId, {
      name: '背部日',
      exercises: [
        {
          name: '坐姿划船',
          sets: [
            { reps: 12, weight_kg: 20, is_warmup: true },
            { reps: 12, weight_kg: 45 },
            { reps: 10, weight_kg: 50 },
          ],
        },
        { name: '平板支撑', sets: [{ duration_seconds: 60 }, { duration_seconds: 60 }] },
      ],
    });
  }

  /**
   * @param {import('node:http').IncomingMessage} req
   * @param {URL} url
   * @param {(data: unknown, status?: number, message?: string) => void} send
   * @param {{ id?: string, is_active?: boolean } | undefined} current
   */
  async function handle(req, url, send, current) {
    const history = url.pathname.match(/^\/api\/v1\/me\/strength\/exercises\/([^/]+)\/history$/);
    if (history) {
      const exercise = exercises.get(history[1]);
      if (!current?.is_active || !current.id) send(null, 401);
      else if (!exercise || exercise.userId !== current.id) send(null, 404, '动作不存在');
      else {
        const limit = Number(url.searchParams.get('limit') ?? 5);
        const sessions = [...workouts.values()]
          .filter(
            (row) =>
              row.userId === current.id && row.sets.some((/** @type {any} */ item) => item.exercise_id === exercise.id),
          )
          .sort((a, b) => b.workout_date.localeCompare(a.workout_date) || b.created_at.localeCompare(a.created_at))
          .slice(0, limit)
          .map((row) => {
            const sets = row.sets.filter((/** @type {any} */ item) => item.exercise_id === exercise.id);
            return {
              workout_id: row.id,
              workout_date: row.workout_date,
              sets: sets.map((/** @type {any} */ item) => {
                const { exercise_id, exercise_order, ...visible } = item;
                return { ...visible, volume_kg: volume(item).toFixed(2), estimated_1rm_kg: e1rm(item) };
              }),
              volume_kg: sets
                .reduce((/** @type {number} */ total, /** @type {any} */ item) => total + volume(item), 0)
                .toFixed(2),
              best_e1rm_kg: null,
            };
          });
        send({ exercise: ref(exercise), records: {}, sessions });
      }
      return true;
    }
    const template = url.pathname.match(/^\/api\/v1\/me\/strength\/templates(?:\/([^/]+))?$/);
    if (template) {
      if (!current?.is_active || !current.id) {
        send(null, 401);
        return true;
      }
      const owner = current.id;
      if (req.method !== 'GET' && req.headers['x-csrf-token'] !== 'ui-csrf') {
        send(null, 403, '请求来源或CSRF令牌不合法');
        return true;
      }
      let body = '';
      if (req.method !== 'GET') for await (const chunk of req) body += chunk;
      const payload = body ? JSON.parse(body) : {};
      const id = template[1];
      if (!id && req.method === 'GET') {
        const mine = [...templates.values()]
          .filter((row) => row.userId === owner)
          .sort((a, b) => a.name.localeCompare(b.name));
        send({ items: mine.map(templateView), total: mine.length, limit: 50, offset: 0 });
      } else if (!id && req.method === 'POST') {
        const saved = saveTemplate(owner, payload);
        if (saved.row) send(templateView(saved.row), 201);
        else send(null, saved.status, saved.message);
      } else {
        const row = templates.get(id ?? '');
        if (!row || row.userId !== owner) send(null, 404, '训练模板不存在');
        else if (req.method === 'GET') send(templateView(row));
        else if (req.method === 'PUT') {
          const saved = saveTemplate(owner, payload, row);
          if (saved.row) send(templateView(saved.row));
          else send(null, saved.status, saved.message);
        } else if (req.method === 'DELETE') {
          templates.delete(row.id);
          send({ deleted: true });
        }
      }
      return true;
    }
    const match = url.pathname.match(
      /^\/api\/v1\/me\/strength\/(workouts|exercises\/suggestions|summary)(?:\/([^/]+)(\/sets)?)?$/,
    );
    if (!match) return false;
    if (!current?.is_active || !current.id) {
      send(null, 401);
      return true;
    }
    const owner = current.id;
    let payload;
    if (req.method !== 'GET') {
      if (req.headers['x-csrf-token'] !== 'ui-csrf') {
        send(null, 403, '请求来源或CSRF令牌不合法');
        return true;
      }
      let body = '';
      for await (const chunk of req) body += chunk;
      payload = body ? JSON.parse(body) : {};
    }
    const [, resource, id, sets] = match;
    const mine = [...workouts.values()]
      .filter((row) => row.userId === owner)
      .sort((a, b) => b.workout_date.localeCompare(a.workout_date) || b.created_at.localeCompare(a.created_at));
    if (resource === 'exercises/suggestions') {
      const q = (url.searchParams.get('q') ?? '').toLowerCase();
      const own = [...exercises.values()].filter((row) => row.userId === owner && row.name.toLowerCase().includes(q));
      const names = new Set(own.map((row) => row.name.toLowerCase()));
      send([
        ...own.map((row) => ({ exercise_id: row.id, ...ref(row), id: undefined })),
        ...CATALOG.filter((item) => !names.has(item.name.toLowerCase()) && item.name.toLowerCase().includes(q)).map(
          (item) => ({ exercise_id: null, ...item }),
        ),
      ]);
    } else if (resource === 'summary') {
      const start = url.searchParams.get('from') ?? '';
      const end = url.searchParams.get('to') ?? '';
      const rows = mine.filter((row) => row.workout_date >= start && row.workout_date <= end).map(summary);
      send({
        start,
        end,
        workout_count: rows.length,
        working_set_count: rows.reduce((total, row) => total + row.working_set_count, 0),
        volume_kg: rows.reduce((total, row) => total + Number(row.volume_kg), 0).toFixed(2),
        muscle_groups: [],
        exercises: [],
        weeks: [],
      });
    } else if (!id && req.method === 'GET') {
      const limit = Number(url.searchParams.get('limit') ?? 20);
      const offset = Number(url.searchParams.get('offset') ?? 0);
      send({ items: mine.slice(offset, offset + limit).map(summary), total: mine.length, limit, offset });
    } else if (!id && req.method === 'POST') {
      const created = create(owner, payload);
      if (created.row) send(detail(created.row), 201);
      else send(null, created.status, created.message);
    } else {
      const row = workouts.get(id ?? '');
      if (!row || row.userId !== owner) send(null, 404, '训练记录不存在');
      else if (sets && req.method === 'PUT') {
        const built = buildSets(owner, payload.exercises);
        if (!built.sets) send(null, built.status, built.message);
        else {
          row.sets = built.sets;
          send(detail(row));
        }
      } else if (req.method === 'GET') send(detail(row));
      else if (req.method === 'PATCH') {
        Object.assign(row, payload);
        send(detail(row));
      } else if (req.method === 'DELETE') {
        workouts.delete(row.id);
        send({ deleted: true });
      }
    }
    return true;
  }

  reset();
  return { handle, reset };
}
