<script lang="ts">
  import { onMount, tick } from 'svelte';
  import { goto } from '$app/navigation';
  import { page } from '$app/state';
  import PageHeader from '#lib/components/PageHeader.svelte';
  import FeedbackState from '#lib/components/FeedbackState.svelte';
  import PageSkeleton from '#lib/components/PageSkeleton.svelte';
  import { pageTitle } from '#lib/site.ts';
  import { generateUuidV4 } from '#lib/gpx-serializer.ts';
  import { useViewContext } from '#lib/view-context.ts';
  import { redirectToLogin } from '#lib/api/auth.ts';
  import { calendarDate } from '#lib/api/activities.ts';
  import {
    createWorkout,
    exerciseSuggestions,
    getWorkout,
    muscleGroupLabels,
    replaceSets,
    StrengthError,
    updateWorkout,
    type ExerciseEntryInput,
    type ExerciseSuggestion,
    type Measure,
    type MuscleGroup,
    type WorkoutView,
  } from '#lib/api/strength.ts';
  import { localDate } from './format.ts';

  let { id = null }: { id?: string | null } = $props();

  interface DraftSet {
    key: number;
    reps: string;
    weight: string;
    duration: string;
    rpe: string | null;
    warmup: boolean;
  }
  interface DraftEntry {
    key: number;
    name: string;
    /** The library entry this block was loaded from; kept while the name is unchanged. */
    original: { id: string; name: string; measure: Measure } | null;
    measure: Measure;
    group: MuscleGroup;
    sets: DraftSet[];
  }

  const view = useViewContext();
  const uid = $props.id();
  const measureLabels: Record<Measure, string> = { weight_reps: '负重 × 次数', reps: '次数', duration: '时长' };
  let keys = 0;
  let workout = $state.raw<WorkoutView | null>(null);
  let loaded = $state(false);
  let loadError = $state('');
  let date = $state('');
  let title = $state('');
  let effort = $state('');
  let notes = $state('');
  let entries = $state<DraftEntry[]>([emptyEntry()]);
  let known = $state.raw(new Map<string, ExerciseSuggestion>());
  let busy = $state(false);
  let error = $state('');
  let invalidField = $state('');
  let disposed = false;
  let request = 0;
  let lookupTimer: ReturnType<typeof setTimeout> | undefined;
  let attempt: { body: string; key: string } | null = null;

  const backHref = $derived(view.href(id ? `/activities/strength/${id}` : '/activities/strength'));
  const suggestionNames = $derived([...known.values()].map((item) => item.name));

  function clearPrivateAndRedirect() {
    workout = null;
    entries = [emptyEntry()];
    title = '';
    effort = '';
    notes = '';
    known = new Map();
    redirectToLogin('expired');
  }

  function emptySet(from?: DraftSet): DraftSet {
    return {
      key: ++keys,
      reps: from?.reps ?? '',
      weight: from?.weight ?? '',
      duration: from?.duration ?? '',
      rpe: null,
      warmup: false,
    };
  }
  function emptyEntry(): DraftEntry {
    return { key: ++keys, name: '', original: null, measure: 'weight_reps', group: 'other', sets: [emptySet()] };
  }

  const lower = (value: string) => value.trim().toLowerCase();
  function linked(entry: DraftEntry) {
    return entry.original && entry.name.trim() === entry.original.name ? entry.original : null;
  }
  function knownMeasure(entry: DraftEntry): Measure | null {
    return linked(entry)?.measure ?? known.get(lower(entry.name))?.measure ?? null;
  }
  const measureOf = (entry: DraftEntry): Measure => knownMeasure(entry) ?? entry.measure;
  const isNew = (entry: DraftEntry) => !!entry.name.trim() && knownMeasure(entry) === null;

  function remember(items: ExerciseSuggestion[]) {
    const next = new Map(known);
    for (const item of items) if (!next.has(item.name.toLowerCase())) next.set(item.name.toLowerCase(), item);
    known = next;
  }

  async function lookup(query: string) {
    try {
      const items = await exerciseSuggestions(query);
      if (!disposed) remember(items);
    } catch (cause) {
      // Suggestions only help typing; a failed lookup leaves the name as typed.
      if (cause instanceof StrengthError && cause.status === 401) clearPrivateAndRedirect();
    }
  }

  function typed(entry: DraftEntry) {
    clearTimeout(lookupTimer);
    const query = entry.name.trim();
    if (query) lookupTimer = setTimeout(() => void lookup(query), 200);
  }

  function fromWorkout(value: WorkoutView) {
    date = value.workout_date;
    title = value.title;
    effort = value.perceived_effort === null ? '' : String(value.perceived_effort);
    notes = value.notes;
    entries = value.exercises.map((entry) => ({
      key: ++keys,
      name: entry.exercise.name,
      original: { id: entry.exercise.id, name: entry.exercise.name, measure: entry.exercise.measure },
      measure: entry.exercise.measure,
      group: entry.exercise.muscle_group,
      sets: entry.sets.map((item) => ({
        key: ++keys,
        reps: item.reps === null ? '' : String(item.reps),
        weight: item.weight_kg === null ? '' : String(Number(item.weight_kg)),
        duration: item.duration_seconds === null ? '' : String(item.duration_seconds),
        rpe: item.rpe,
        warmup: item.is_warmup,
      })),
    }));
  }

  onMount(() => {
    void lookup('');
    if (id) {
      const token = ++request;
      getWorkout(id)
        .then((value) => {
          if (disposed || token !== request) return;
          workout = value;
          fromWorkout(value);
          loaded = true;
        })
        .catch((cause) => {
          if (disposed || token !== request) return;
          if (cause instanceof StrengthError && cause.status === 401) clearPrivateAndRedirect();
          else loadError = cause instanceof Error ? cause.message : '暂时读不到这次训练';
        });
    } else {
      if (!date) date = localDate(new Date());
      loaded = true;
    }
    return () => {
      disposed = true;
      request++;
      clearTimeout(lookupTimer);
    };
  });

  const field = (entry: DraftEntry, item: DraftSet | null, name: string) =>
    `${uid}-${entry.key}-${item?.key ?? 'x'}-${name}`;

  class DraftError extends Error {
    field: string;
    constructor(message: string, target: string) {
      super(message);
      this.field = target;
    }
  }

  function count(value: string, max: number, label: string, target: string, required: boolean): number | null {
    const text = value.trim();
    if (!text) {
      if (required) throw new DraftError(`${label}需要填写`, target);
      return null;
    }
    if (!/^\d+$/.test(text) || Number(text) > max) throw new DraftError(`${label}需为 0–${max} 的整数`, target);
    return Number(text);
  }

  function weight(value: string, target: string): number | null {
    const text = value.trim();
    if (!text) return null;
    if (!/^\d{1,4}(?:\.\d{1,2})?$/.test(text) || Number(text) > 1000)
      throw new DraftError('重量需为 0–1000 kg，最多两位小数', target);
    return Number(text);
  }

  function build(): ExerciseEntryInput[] {
    return entries.map((entry, index) => {
      const name = entry.name.trim();
      if (!name) throw new DraftError(`第 ${index + 1} 个动作需要名称`, field(entry, null, 'name'));
      const measure = measureOf(entry);
      const sets = entry.sets.map((item, setIndex) => {
        const prefix = `${name}第 ${setIndex + 1} 组的`;
        const reps =
          measure === 'duration' ? null : count(item.reps, 1000, prefix + '次数', field(entry, item, 'reps'), true);
        return {
          reps,
          // Preserve optional weight on weighted duration exercises (e.g. weighted plank) when editing.
          weight_kg: measure === 'reps' ? null : weight(item.weight, field(entry, item, 'weight')),
          duration_seconds:
            measure === 'duration'
              ? count(item.duration, 86400, prefix + '时长（秒）', field(entry, item, 'duration'), true)
              : null,
          rpe: item.rpe === null ? null : Number(item.rpe),
          is_warmup: item.warmup,
        };
      });
      const original = linked(entry);
      if (original) return { exercise_id: original.id, sets };
      return isNew(entry) ? { name, measure: entry.measure, muscle_group: entry.group, sets } : { name, sets };
    });
  }

  function requestKey(body: unknown): string {
    // A retry of the same draft reuses its key, so a save whose response was lost lands once.
    const text = JSON.stringify(body);
    if (attempt?.body !== text) attempt = { body: text, key: generateUuidV4() };
    return attempt.key;
  }

  async function save(event: SubmitEvent) {
    event.preventDefault();
    if (busy) return;
    error = invalidField = '';
    const dateFieldId = `${uid}-date`;
    const titleFieldId = `${uid}-title`;
    let exercises: ExerciseEntryInput[];
    try {
      if (!calendarDate(date) || date < '1900-01-01' || date > '2100-12-31') {
        throw new DraftError('请填写 1900–2100 年之间的有效训练日期', dateFieldId);
      }
      if (id && !title.trim()) {
        throw new DraftError('请填写训练标题', titleFieldId);
      }
      exercises = build();
    } catch (cause) {
      if (!(cause instanceof DraftError)) throw cause;
      error = cause.message;
      invalidField = cause.field;
      await tick();
      document.getElementById(cause.field)?.focus();
      return;
    }
    const meta = {
      workout_date: date,
      notes: notes.trim(),
      perceived_effort: effort ? Number(effort) : null,
    };
    const token = ++request;
    busy = true;
    try {
      let saved: WorkoutView;
      if (id) {
        // Update metadata first so a validation/auth failure never half-replaces sets, and
        // replaceSets computes new_records against the updated workout_date.
        await updateWorkout(id, { ...meta, title: title.trim() });
        saved = await replaceSets(id, exercises);
      } else {
        const body = { ...meta, title: title.trim() || null, exercises };
        saved = await createWorkout(body, requestKey(body));
      }
      if (disposed || token !== request) return;
      await goto(view.href(`/activities/strength/${saved.id}`));
    } catch (cause) {
      if (disposed || token !== request) return;
      if (cause instanceof StrengthError && cause.status === 401) clearPrivateAndRedirect();
      else error = cause instanceof Error ? cause.message : '暂时无法保存训练';
    } finally {
      if (!disposed && token === request) busy = false;
    }
  }

  function addSet(entry: DraftEntry) {
    entry.sets.push(emptySet(entry.sets.at(-1)));
  }
  function removeSet(entry: DraftEntry, item: DraftSet) {
    entry.sets = entry.sets.filter((candidate) => candidate !== item);
  }
  async function addEntry() {
    const entry = emptyEntry();
    entries.push(entry);
    await tick();
    document.getElementById(field(entry, null, 'name'))?.focus();
  }
  function removeEntry(entry: DraftEntry) {
    entries = entries.filter((candidate) => candidate !== entry);
  }
</script>

<svelte:head><title>{pageTitle(id ? '编辑训练' : '记录力量训练', page.data.site)}</title></svelte:head>

<div class="editorial-page workout-form-page">
  <PageHeader title={id ? '编辑训练' : '记录力量训练'} />

  {#if id && !loaded && !loadError}
    <PageSkeleton title="正在读取训练…" />
  {:else if loadError}
    <FeedbackState kind="error" title="暂时读不到这次训练"
      ><p>{loadError}</p>
      <a class="text-primary underline" href={view.href('/activities/strength')}>返回训练记录</a></FeedbackState
    >
  {:else}
    <datalist id={uid + '-names'}>
      {#each suggestionNames as name (name)}<option value={name}></option>{/each}
    </datalist>
    <form class="workout-form" onsubmit={save} novalidate data-testid="strength-form">
      <fieldset class="meta-fields" disabled={busy}>
        <legend class="sr-only">训练信息</legend>
        <label class="block-field"
          >日期 <input
            id={uid + '-date'}
            class="text-field"
            type="date"
            bind:value={date}
            required
            min="1900-01-01"
            max="2100-12-31"
            aria-invalid={invalidField === `${uid}-date`}
          /></label
        >
        <label class="block-field"
          >标题 <input
            id={uid + '-title'}
            class="text-field"
            bind:value={title}
            maxlength="120"
            required={!!id}
            aria-invalid={invalidField === `${uid}-title`}
            placeholder={id ? undefined : '留空按时间命名'}
          /></label
        >
      </fieldset>

      {#each entries as entry, index (entry.key)}
        {@const measure = measureOf(entry)}
        <fieldset class="section-hairline exercise-block" disabled={busy} data-testid="strength-exercise">
          <legend class="sr-only">动作 {index + 1}</legend>
          <div class="exercise-head">
            <label class="block-field exercise-name"
              >动作 {index + 1}
              <input
                id={field(entry, null, 'name')}
                class="text-field"
                bind:value={entry.name}
                oninput={() => typed(entry)}
                list={uid + '-names'}
                maxlength="60"
                autocomplete="off"
                required
                aria-invalid={invalidField === field(entry, null, 'name')}
                placeholder="如：坐姿划船"
              /></label
            >
            {#if entries.length > 1}<button type="button" class="button-text" onclick={() => removeEntry(entry)}
                >删除动作</button
              >{/if}
          </div>
          {#if isNew(entry)}
            <div class="new-exercise">
              <label class="block-field"
                >计量方式
                <select class="text-field" bind:value={entry.measure}>
                  {#each Object.entries(measureLabels) as [value, label] (value)}<option {value}>{label}</option>{/each}
                </select></label
              >
              <label class="block-field"
                >部位
                <select class="text-field" bind:value={entry.group}>
                  {#each Object.entries(muscleGroupLabels) as [value, label] (value)}<option {value}>{label}</option
                    >{/each}
                </select></label
              >
            </div>
          {/if}
          <ol class="set-rows">
            {#each entry.sets as item, setIndex (item.key)}
              <li class="set-row">
                <span class="set-number" aria-hidden="true">{setIndex + 1}</span>
                {#if measure === 'weight_reps'}
                  <label class="set-field"
                    ><span class="set-label">kg</span><input
                      id={field(entry, item, 'weight')}
                      class="text-field"
                      bind:value={item.weight}
                      inputmode="decimal"
                      aria-label={`第 ${setIndex + 1} 组重量（kg）`}
                      aria-invalid={invalidField === field(entry, item, 'weight')}
                    /></label
                  >
                {/if}
                {#if measure === 'duration'}
                  <label class="set-field"
                    ><span class="set-label">秒</span><input
                      id={field(entry, item, 'duration')}
                      class="text-field"
                      bind:value={item.duration}
                      inputmode="numeric"
                      aria-label={`第 ${setIndex + 1} 组时长（秒）`}
                      aria-invalid={invalidField === field(entry, item, 'duration')}
                    /></label
                  >
                {:else}
                  <label class="set-field"
                    ><span class="set-label">次</span><input
                      id={field(entry, item, 'reps')}
                      class="text-field"
                      bind:value={item.reps}
                      inputmode="numeric"
                      aria-label={`第 ${setIndex + 1} 组次数`}
                      aria-invalid={invalidField === field(entry, item, 'reps')}
                    /></label
                  >
                {/if}
                <label class="warmup"><input type="checkbox" bind:checked={item.warmup} />热身</label>
                {#if entry.sets.length > 1}<button
                    type="button"
                    class="button-text remove-set"
                    aria-label={`删除第 ${setIndex + 1} 组`}
                    onclick={() => removeSet(entry, item)}>×</button
                  >{/if}
              </li>
            {/each}
          </ol>
          <button type="button" class="button-secondary add-set" onclick={() => addSet(entry)}>加一组</button>
        </fieldset>
      {/each}

      <div class="form-actions-row">
        <button type="button" class="button-secondary" disabled={busy} onclick={() => void addEntry()}>添加动作</button>
      </div>

      <fieldset class="section-hairline meta-fields" disabled={busy}>
        <legend class="sr-only">训练感受</legend>
        <label class="block-field"
          >主观强度
          <select class="text-field" bind:value={effort}>
            <option value="">未填写</option>
            {#each Array.from({ length: 10 }, (_, index) => String(index + 1)) as value (value)}<option {value}
                >{value} / 10</option
              >{/each}
          </select></label
        >
        <label class="block-field notes"
          >备注 <textarea class="text-field" bind:value={notes} maxlength="5000" rows="3"></textarea></label
        >
      </fieldset>

      {#if error}<p role="alert" class="form-error">{error}</p>{/if}
      <div class="form-actions-row">
        <button type="submit" class="button-primary" disabled={busy} data-testid="strength-save"
          >{busy ? '正在保存…' : '保存训练'}</button
        >
        <a class="button-secondary" href={backHref}>取消</a>
      </div>
    </form>
  {/if}
</div>

<style>
  .workout-form-page {
    display: grid;
    gap: var(--space-6);
    min-width: 0;
  }
  .workout-form {
    display: grid;
    gap: var(--space-6);
    max-width: 44rem;
    min-width: 0;
  }
  fieldset {
    min-width: 0;
    margin: 0;
    border-inline: 0;
    border-bottom: 0;
  }
  .meta-fields {
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(12rem, 1fr));
    gap: var(--space-4);
  }
  .meta-fields .notes {
    grid-column: 1 / -1;
  }
  .exercise-block {
    display: grid;
    gap: var(--space-3);
  }
  .exercise-head {
    display: flex;
    flex-wrap: wrap;
    align-items: end;
    gap: var(--space-3);
  }
  .exercise-name {
    flex: 1 1 16rem;
    min-width: 0;
  }
  .new-exercise {
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(10rem, 1fr));
    gap: var(--space-3);
  }
  .set-rows {
    display: grid;
    gap: var(--space-2);
  }
  .set-row {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--space-2) var(--space-3);
  }
  .set-number {
    width: 1.5rem;
    color: var(--muted-foreground);
    font-family: var(--font-mono);
    font-variant-numeric: tabular-nums;
    text-align: end;
  }
  .set-field {
    display: flex;
    align-items: center;
    gap: var(--space-1);
  }
  .set-field .text-field {
    /* Number, weight, reps, warm-up and remove stay on one line down to a 390px phone. */
    width: clamp(3.75rem, 18vw, 6rem);
    font-family: var(--font-mono);
    font-variant-numeric: tabular-nums;
  }
  .set-label {
    order: 1;
    color: var(--muted-foreground);
    font-family: var(--font-mono);
    font-size: var(--text-small);
  }
  .warmup {
    display: inline-flex;
    align-items: center;
    gap: var(--space-1);
    min-height: 2.75rem;
    font-size: var(--text-small);
  }
  .remove-set {
    min-width: 2.75rem;
    min-height: 2.75rem;
  }
  .add-set {
    justify-self: start;
  }
  .form-actions-row {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-3);
  }
  .form-error {
    color: var(--error);
  }
</style>
