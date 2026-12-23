<script lang="ts">
  import { onMount, tick } from 'svelte';
  import { fly, slide } from 'svelte/transition';
  import { goto } from '$app/navigation';
  import { page } from '$app/state';
  import PageHeader from '#lib/components/PageHeader.svelte';
  import StrengthSheet from './StrengthSheet.svelte';
  import SetNumberField from './SetNumberField.svelte';
  import EffortSlider from './EffortSlider.svelte';
  import FeedbackState from '#lib/components/FeedbackState.svelte';
  import PageSkeleton from '#lib/components/PageSkeleton.svelte';
  import DatePicker from '#lib/components/DatePicker.svelte';
  import { pageTitle } from '#lib/site.ts';
  import { generateUuidV4 } from '#lib/gpx-serializer.ts';
  import { useViewContext } from '#lib/view-context.ts';
  import { redirectToLogin } from '#lib/api/auth.ts';
  import { calendarDate } from '#lib/api/activities.ts';
  import {
    createWorkout,
    exerciseSuggestions,
    getWorkout,
    listTemplates,
    muscleGroupLabels,
    previousSession,
    replaceSets,
    setLabel,
    StrengthError,
    updateWorkout,
    type ExerciseEntryInput,
    type ExerciseSuggestion,
    type Measure,
    type MuscleGroup,
    type PreviousSession,
    type TemplateView,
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
    /** Ticked off: only done sets are saved. A template's sets start as a plan, unticked. */
    done: boolean;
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
  const timezone = $derived(page.data.user?.timezone || Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC');
  const TEMPLATE_PREVIEW = 6;
  let templates = $state.raw<TemplateView[] | null>(null);
  let showAllTemplates = $state(false);
  let activeTemplate = $state('');
  let templateBaseline = '';
  let pendingTemplate = $state<TemplateView | null>(null);
  let replaceDialog = $state<HTMLDialogElement>(null!);
  let replaceOpener: HTMLElement | null = null;
  let removal = $state.raw<{ entry: DraftEntry; kind: 'exercise' | 'set'; title: string; count: number } | null>(null);
  let removeDialog = $state<HTMLDialogElement>(null!);
  let stagger = false;
  const entryDelay = (index: number) => (still() || !stagger ? 0 : Math.min(index, 6) * 50);
  /** Last session per library exercise id; null once read and empty. */
  let previous = $state.raw(new Map<string, PreviousSession | null>());
  const requested = new Set<string>();
  const visibleTemplates = $derived(
    templates ? (showAllTemplates ? templates : templates.slice(0, TEMPLATE_PREVIEW)) : [],
  );
  // Counted like the saved workout's header: only ticked sets, warm-ups apart from working sets.
  const totals = $derived.by(() => {
    const all = entries.flatMap((entry) => entry.sets);
    const done = all.filter((item) => item.done);
    const warmups = done.filter((item) => item.warmup).length;
    const parts = [`${entries.filter((entry) => entry.sets.some((item) => item.done)).length} 个动作`];
    parts.push(done.length < all.length ? `已完成 ${done.length}/${all.length} 组` : `${done.length - warmups} 组`);
    if (warmups && done.length === all.length) parts.push(`热身 ${warmups} 组`);
    return parts.join(' · ');
  });

  function todayInZone(): string {
    try {
      return new Intl.DateTimeFormat('en-CA', {
        timeZone: timezone,
        year: 'numeric',
        month: '2-digit',
        day: '2-digit',
      }).format(new Date());
    } catch {
      return localDate(new Date());
    }
  }

  function clearPrivateAndRedirect() {
    workout = null;
    entries = [emptyEntry()];
    title = '';
    effort = '';
    notes = '';
    known = new Map();
    templates = null;
    activeTemplate = '';
    templateBaseline = '';
    pendingTemplate = null;
    previous = new Map();
    requested.clear();
    removal = null;
    if (removeDialog?.open) removeDialog.close();
    if (replaceDialog?.open) replaceDialog.close();
    redirectToLogin('expired');
  }

  function emptySet(from?: DraftSet, done = !!id): DraftSet {
    return {
      key: ++keys,
      reps: from?.reps ?? '',
      weight: from?.weight ?? '',
      duration: from?.duration ?? '',
      rpe: null,
      warmup: false,
      // New workouts tick off sets as they are completed; editing an existing workout keeps new rows active.
      done,
    };
  }

  function entriesSignature(list: DraftEntry[]): string {
    return JSON.stringify(
      list.map((entry) => [
        entry.name.trim(),
        entry.measure,
        entry.group,
        entry.sets.map((s) => [s.reps.trim(), s.weight.trim(), s.duration.trim(), s.warmup, s.done]),
      ]),
    );
  }

  function hasProgress(): boolean {
    if (entries.some((entry) => entry.sets.some((item) => item.done))) return true;
    if (activeTemplate) return entriesSignature(entries) !== templateBaseline;
    return entries.some(
      (entry) =>
        entry.name.trim() !== '' ||
        entry.sets.some((item) => item.reps.trim() || item.weight.trim() || item.duration.trim() || item.warmup),
    );
  }

  /** Lays out a template's exercises and planned sets, all unticked, and names the workout after it. */
  function applyTemplate(template: TemplateView) {
    const previousName = templates?.find((item) => item.id === activeTemplate)?.name;
    if (!title.trim() || title === previousName) title = template.name;
    activeTemplate = template.id;
    stagger = true;
    entries = template.exercises.map((entry) => ({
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
        rpe: null,
        warmup: item.is_warmup,
        done: false,
      })),
    }));
    templateBaseline = entriesSignature(entries);
    void tick().then(() => {
      stagger = false;
    });
  }

  function chooseTemplate(template: TemplateView, trigger: HTMLElement) {
    if (template.id === activeTemplate && !hasProgress()) return;
    if (hasProgress()) {
      pendingTemplate = template;
      replaceOpener = trigger;
      replaceDialog.showModal();
      return;
    }
    applyTemplate(template);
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
  const exerciseIdOf = (entry: DraftEntry): string | null =>
    linked(entry)?.id ?? known.get(lower(entry.name))?.exercise_id ?? null;
  const blank = (entry: DraftEntry) => entry.sets.every((item) => !item.reps && !item.weight && !item.duration);

  async function loadPrevious(exerciseId: string) {
    try {
      const value = await previousSession(exerciseId, id);
      if (!disposed) previous = new Map(previous).set(exerciseId, value);
    } catch (cause) {
      // "上次" only saves typing; without it the form works the same.
      if (cause instanceof StrengthError && cause.status === 401) clearPrivateAndRedirect();
    }
  }
  // Each library exercise that appears in the form is looked up once.
  $effect(() => {
    for (const entry of entries) {
      const exerciseId = exerciseIdOf(entry);
      if (exerciseId && !requested.has(exerciseId)) {
        requested.add(exerciseId);
        void loadPrevious(exerciseId);
      }
    }
  });
  function usePrevious(entry: DraftEntry, session: PreviousSession) {
    entry.sets = session.sets.map((item) => ({
      key: ++keys,
      reps: item.reps === null ? '' : String(item.reps),
      weight: item.weight_kg === null ? '' : String(Number(item.weight_kg)),
      duration: item.duration_seconds === null ? '' : String(item.duration_seconds),
      // RPE is felt during a workout and is not editable in the Web form, so never carry it forward silently.
      rpe: null,
      warmup: item.is_warmup,
      // Last time's numbers are this session's plan in new mode, and active sets when editing a past workout.
      done: !!id,
    }));
  }
  function shortDate(value: string): string {
    const day = `${Number(value.slice(5, 7))}.${Number(value.slice(8, 10))}`;
    return value.slice(0, 4) === todayInZone().slice(0, 4) ? day : `${value.slice(0, 4)}.${day}`;
  }
  function previousSummary(session: PreviousSession): string {
    const working = session.sets.filter((item) => !item.is_warmup);
    const shown = working.length ? working : session.sets;
    const text = shown.map(setLabel).join('，');
    return working.length ? text : `${text}（热身）`;
  }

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
        done: true,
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
      if (!date) date = todayInZone();
      loaded = true;
      const token = request;
      const requestedTemplate = page.url.searchParams.get('template');
      listTemplates()
        .then((items) => {
          if (disposed || token !== request) return;
          templates = items;
          if (requestedTemplate && !activeTemplate && !hasProgress()) {
            const match = items.find((item) => item.id === requestedTemplate);
            if (match) {
              const index = items.indexOf(match);
              if (index >= TEMPLATE_PREVIEW) showAllTemplates = true;
              applyTemplate(match);
            }
          }
        })
        .catch((cause) => {
          // Templates only save typing; without them the form starts blank as before.
          if (!disposed && cause instanceof StrengthError && cause.status === 401) clearPrivateAndRedirect();
        });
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
    const text = value.trim().replace(',', '.');
    if (!text) return null;
    if (!/^\d{1,4}(?:\.\d{1,2})?$/.test(text) || Number(text) > 1000)
      throw new DraftError('重量需为 0–1000 kg，最多两位小数', target);
    return Number(text);
  }

  function build(): ExerciseEntryInput[] {
    // Unticked sets are the part of the plan that was not done; an exercise with none ticked is left out.
    const started = entries.filter((entry) => entry.sets.some((item) => item.done));
    if (!started.length) {
      const first = entries[0];
      throw new DraftError('还没有打勾完成的组', first ? field(first, first.sets[0] ?? null, 'done') : `${uid}-title`);
    }
    return started.map((entry) => {
      const index = entries.indexOf(entry);
      const name = entry.name.trim();
      if (!name) throw new DraftError(`第 ${index + 1} 个动作需要名称`, field(entry, null, 'name'));
      const measure = measureOf(entry);
      const done = entry.sets.flatMap((item, setIndex) => (item.done ? [{ item, setIndex }] : []));
      const sets = done.map(({ item, setIndex }) => {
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
    const dateFieldId = `${uid}-date-field`;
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
      const target = document.getElementById(cause.field);
      // The date field is the shared DatePicker; its own input takes the focus.
      (target?.matches('input, button, textarea, select') ? target : target?.querySelector('input'))?.focus();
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
  const still = () => matchMedia('(prefers-reduced-motion: reduce)').matches;
  /** Ticking a set: the button pops and the tick is drawn, so the check-off registers without looking twice. */
  function toggleDone(item: DraftSet, button: HTMLButtonElement) {
    item.done = !item.done;
    if (!item.done || still()) return;
    button.animate([{ transform: 'scale(0.82)' }, { transform: 'scale(1.12)' }, { transform: 'scale(1)' }], {
      duration: 280,
      easing: 'cubic-bezier(0.34, 1.56, 0.64, 1)',
    });
    button.querySelector('path')?.animate([{ strokeDashoffset: 14 }, { strokeDashoffset: 0 }], {
      duration: 220,
      delay: 40,
      easing: 'ease-out',
      fill: 'backwards',
    });
  }
  function requestRemoval(entry: DraftEntry, kind: 'exercise' | 'set') {
    const affected = kind === 'exercise' ? entry.sets : entry.sets.slice(-1);
    const count = affected.filter((item) => item.done).length;
    if (!count) {
      void remove(entry, kind);
      return;
    }
    const name = entry.name.trim() || `动作 ${entries.indexOf(entry) + 1}`;
    const title = kind === 'exercise' ? `删除动作“${name}”？` : `删除“${name}”第 ${entry.sets.length} 组？`;
    removal = { entry, kind, title, count };
    removeDialog.showModal();
  }

  async function remove(entry: DraftEntry, kind: 'exercise' | 'set') {
    const index = entries.indexOf(entry);
    if (index < 0) return;
    if (kind === 'exercise') {
      entries.splice(index, 1);
    } else {
      entry.sets.pop();
    }
    await tick();
    const next = entries[index] ?? entries.at(-1);
    if (!next) return;
    const focusId = kind === 'exercise' ? field(next, null, 'name') : field(entry, entry.sets.at(-1)!, 'done');
    document.getElementById(focusId)?.focus();
  }
  /** An empty field scrubs from the set above it, so the second set starts where the first ended. */
  const above = (entry: DraftEntry, item: DraftSet, key: 'reps' | 'weight' | 'duration') =>
    entry.sets[entry.sets.indexOf(item) - 1]?.[key] ?? '';
  async function addEntry() {
    const entry = emptyEntry();
    entries.push(entry);
    await tick();
    document.getElementById(field(entry, null, 'name'))?.focus();
  }
</script>

<svelte:head><title>{pageTitle(id ? '编辑训练' : '记录力量训练', page.data.site)}</title></svelte:head>

<StrengthSheet narrow testId="strength-form-receipt">
  {#snippet header()}
    <PageHeader
      title={id ? '编辑训练' : '记录力量训练'}
      back={{ href: backHref, label: id ? '训练详情' : '力量训练' }}
    />
  {/snippet}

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
      {#if !id && templates !== null}
        <div class="templates">
          {#if templates.length}
            <div class="template-list" role="group" aria-label="训练模板">
              {#each visibleTemplates as template (template.id)}
                <button
                  type="button"
                  class="template-chip"
                  aria-pressed={activeTemplate === template.id}
                  disabled={busy}
                  onclick={(event) => chooseTemplate(template, event.currentTarget)}
                  ><span class="template-name">{template.name}</span><span class="template-meta"
                    >{template.exercises.length} 个动作 · {template.exercises.reduce(
                      (sum, entry) => sum + entry.sets.length,
                      0,
                    )} 组</span
                  ></button
                >
              {/each}
            </div>
            {#if templates.length > TEMPLATE_PREVIEW}
              <button
                type="button"
                class="link-button template-more"
                onclick={() => (showAllTemplates = !showAllTemplates)}
                >{showAllTemplates ? '收起模板' : `展开全部模板（${templates.length}）`}</button
              >
            {/if}
          {:else}
            <p class="template-empty">还没有训练模板：保存一次训练后，在它的详情页“存为模板”。</p>
          {/if}
        </div>
      {/if}

      <fieldset class="session" disabled={busy}>
        <legend class="sr-only">训练信息</legend>
        <div id={uid + '-date-field'} class="date">
          <DatePicker label="日期" bind:value={date} {timezone} required disabled={busy} />
        </div>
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

      <ol class="exercises" aria-label="动作">
        {#each entries as entry, index (entry.key)}
          {@const measure = measureOf(entry)}
          {@const last = previous.get(exerciseIdOf(entry) ?? '')}
          <li class="exercise" in:fly={{ y: 12, duration: still() ? 0 : 240, delay: entryDelay(index) }}>
            <fieldset disabled={busy} data-testid="strength-exercise">
              <legend class="sr-only">动作 {index + 1}</legend>
              <div class="exercise-head">
                <input
                  id={field(entry, null, 'name')}
                  class="text-field exercise-name"
                  bind:value={entry.name}
                  oninput={() => typed(entry)}
                  list={uid + '-names'}
                  maxlength="60"
                  autocomplete="off"
                  required
                  aria-label={`动作 ${index + 1}`}
                  aria-invalid={invalidField === field(entry, null, 'name')}
                  placeholder="动作名称"
                />
                {#if entries.length > 1}<button
                    type="button"
                    class="icon-button"
                    aria-label="删除动作"
                    onclick={() => requestRemoval(entry, 'exercise')}
                    ><svg viewBox="0 0 16 16" width="14" height="14" aria-hidden="true"
                      ><path d="m4 4 8 8M12 4l-8 8" /></svg
                    ></button
                  >{/if}
              </div>
              {#if last && last.sets.length}
                <p class="previous">
                  <span class="previous-text">上次 {shortDate(last.workout_date)} · {previousSummary(last)}</span
                  >{#if blank(entry)}<button type="button" class="link-button" onclick={() => usePrevious(entry, last)}
                      >照上次</button
                    >{/if}
                </p>
              {/if}
              {#if isNew(entry)}
                <div class="new-exercise">
                  <label class="block-field"
                    >计量方式
                    <select class="text-field" bind:value={entry.measure}>
                      {#each Object.entries(measureLabels) as [value, label] (value)}<option {value}>{label}</option
                        >{/each}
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
              <div class="sets" class:single={measure !== 'weight_reps'}>
                <div class="set-row set-head" aria-hidden="true">
                  <span title="点组号标记热身组">组</span>
                  {#if measure === 'weight_reps'}<span>kg</span>{/if}
                  <span>{measure === 'duration' ? '秒' : '次'}</span>
                  <span>完成</span>
                </div>
                <ol class="set-rows">
                  {#each entry.sets as item, setIndex (item.key)}
                    <li class="set-row" class:pending={!item.done} transition:slide={{ duration: still() ? 0 : 180 }}>
                      <!-- The set number doubles as the warm-up switch, as in most lifting logs: it reads 热 when on. -->
                      <button
                        type="button"
                        class="set-number"
                        aria-pressed={item.warmup}
                        aria-label={`第 ${setIndex + 1} 组是热身组`}
                        title="标记为热身组"
                        onclick={() => (item.warmup = !item.warmup)}>{item.warmup ? '热' : setIndex + 1}</button
                      >
                      {#if measure === 'weight_reps'}
                        <SetNumberField
                          id={field(entry, item, 'weight')}
                          bind:value={item.weight}
                          label={`第 ${setIndex + 1} 组重量（kg）`}
                          range={{ step: 2.5, min: 0, max: 1000 }}
                          base={() => above(entry, item, 'weight')}
                          inputmode="decimal"
                          invalid={invalidField === field(entry, item, 'weight')}
                          muted={item.warmup || !item.done}
                        />
                      {/if}
                      {#if measure === 'duration'}
                        <SetNumberField
                          id={field(entry, item, 'duration')}
                          bind:value={item.duration}
                          label={`第 ${setIndex + 1} 组时长（秒）`}
                          range={{ step: 5, min: 5, max: 86400 }}
                          base={() => above(entry, item, 'duration')}
                          invalid={invalidField === field(entry, item, 'duration')}
                          muted={item.warmup || !item.done}
                        />
                      {:else}
                        <SetNumberField
                          id={field(entry, item, 'reps')}
                          bind:value={item.reps}
                          label={`第 ${setIndex + 1} 组次数`}
                          range={{ step: 1, min: 1, max: 1000 }}
                          base={() => above(entry, item, 'reps')}
                          invalid={invalidField === field(entry, item, 'reps')}
                          muted={item.warmup || !item.done}
                        />
                      {/if}
                      <button
                        id={field(entry, item, 'done')}
                        type="button"
                        class="check"
                        aria-pressed={item.done}
                        aria-label={`第 ${setIndex + 1} 组已完成`}
                        onclick={(event) => toggleDone(item, event.currentTarget)}
                        ><svg viewBox="0 0 16 16" width="16" height="16" aria-hidden="true"
                          ><path d="m3.5 8.5 3 3 6-7" /></svg
                        ></button
                      >
                    </li>
                  {/each}
                </ol>
              </div>
              <p class="set-tools">
                <button type="button" class="link-button" onclick={() => addSet(entry)}>+ 加一组</button
                >{#if entry.sets.length > 1}<button
                    type="button"
                    class="link-button quiet"
                    onclick={() => requestRemoval(entry, 'set')}>− 减一组</button
                  >{/if}
              </p>
            </fieldset>
          </li>
        {/each}
      </ol>
      <button type="button" class="button-secondary add-exercise" disabled={busy} onclick={() => void addEntry()}
        >+ 添加动作</button
      >

      <fieldset class="feel" disabled={busy}>
        <legend class="sr-only">感受与备注</legend>
        <EffortSlider bind:value={effort} />
        <label class="block-field"
          >备注 <textarea class="text-field" bind:value={notes} maxlength="5000" rows="3"></textarea></label
        >
      </fieldset>

      {#if error}<p role="alert" class="form-error">{error}</p>{/if}
      <div class="actions">
        <p class="totals" aria-live="polite">{totals}</p>
        <a class="button-secondary" href={backHref}>取消</a>
        <button type="submit" class="button-primary" disabled={busy} data-testid="strength-save"
          >{busy ? '正在保存…' : '保存训练'}</button
        >
      </div>
    </form>

    <dialog bind:this={removeDialog} aria-labelledby={uid + '-remove-title'} onclose={() => (removal = null)}>
      <h2 id={uid + '-remove-title'} class="text-xl font-semibold">{removal?.title}</h2>
      <p class="mt-2 text-muted-foreground">将删除 {removal?.count} 组已完成的记录。</p>
      <div class="mt-4 flex flex-wrap justify-end gap-2">
        <button class="button-secondary min-h-11" type="button" onclick={() => removeDialog.close()}>取消</button>
        <button
          class="button-primary min-h-11"
          type="button"
          onclick={() => {
            removeDialog.close();
            if (removal) void remove(removal.entry, removal.kind);
          }}>确认删除</button
        >
      </div>
    </dialog>

    <dialog
      bind:this={replaceDialog}
      aria-labelledby="template-replace-title"
      onclose={() => {
        if (replaceOpener?.isConnected) replaceOpener.focus();
        replaceOpener = null;
        pendingTemplate = null;
      }}
    >
      <h2 class="text-xl font-semibold" id="template-replace-title">改用模板“{pendingTemplate?.name}”？</h2>
      <p class="mt-2 text-muted-foreground">当前已填写或打勾的组会被该模板替换。</p>
      <div class="mt-4 flex flex-wrap justify-end gap-2">
        <button class="button-secondary min-h-11" type="button" onclick={() => replaceDialog.close()}>取消</button>
        <button
          class="button-primary min-h-11"
          type="button"
          onclick={() => {
            if (pendingTemplate) applyTemplate(pendingTemplate);
            replaceDialog.close();
          }}>替换当前内容</button
        >
      </div>
    </dialog>
  {/if}
</StrengthSheet>

<style>
  /* One narrow column, the way the workout reads once saved: when and what, then each exercise with its sets,
     then how it felt. Exercises are divided by hairlines, not boxed. */
  .workout-form {
    container-type: inline-size;
    display: grid;
    gap: var(--space-6);
    min-width: 0;
  }
  fieldset {
    min-width: 0;
    margin: 0;
    padding: 0;
    border: 0;
  }
  .templates {
    display: grid;
    gap: var(--space-2);
  }
  /* Templates are the first choice on a new workout: one tap lays out its exercises and planned sets. */
  .template-list {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-2);
  }
  .template-chip {
    display: grid;
    gap: 0.125rem;
    min-height: 2.75rem;
    padding: var(--space-2) var(--space-4);
    border: 1px solid var(--control-border);
    border-radius: var(--radius-control);
    background: var(--surface);
    text-align: left;
    cursor: pointer;
  }
  .template-chip[aria-pressed='true'] {
    border-color: var(--primary);
    background: color-mix(in srgb, var(--primary) 10%, var(--surface));
  }
  @media (hover: hover) {
    .template-chip:not(:disabled):hover {
      border-color: var(--control-hover-border);
    }
  }
  .template-chip:focus-visible {
    outline: 2px solid var(--ring);
    outline-offset: 2px;
  }
  .template-name {
    font-weight: var(--weight-semibold);
  }
  .template-meta,
  .template-empty {
    color: var(--muted-foreground);
    font-size: var(--text-caption);
  }
  .template-empty {
    font-size: var(--text-small);
  }
  .template-more {
    justify-self: start;
  }
  .session {
    display: grid;
    grid-template-columns: minmax(0, 13rem) minmax(0, 1fr);
    align-items: end;
    gap: var(--space-4);
  }
  .session .text-field {
    min-height: 2.75rem;
  }
  .date :global(label) {
    font-size: var(--text-small);
    font-weight: var(--weight-semibold);
  }
  @container (max-width: 26rem) {
    .session {
      grid-template-columns: minmax(0, 1fr);
    }
  }

  .exercises {
    display: grid;
    border-top: 1px solid var(--border);
  }
  .exercise {
    padding-block: var(--space-6);
    border-bottom: 1px solid var(--border);
  }
  .exercise > fieldset {
    display: grid;
    gap: var(--space-3);
  }
  .exercise-head {
    display: flex;
    align-items: center;
    gap: var(--space-2);
  }
  .exercise-name {
    flex: 1;
    min-width: 0;
    font-weight: var(--weight-semibold);
  }
  .previous {
    display: flex;
    flex-wrap: wrap;
    align-items: baseline;
    gap: var(--space-1) var(--space-3);
    color: var(--muted-foreground);
    font-size: var(--text-small);
  }
  .previous-text {
    font-variant-numeric: tabular-nums;
  }
  .new-exercise {
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(9rem, 1fr));
    gap: var(--space-3);
  }

  /* Sets: number (warm-up toggle), the values, and a ✓ check-off. Fields are filled wells without a border
     until hovered or focused, so a column of sets reads as numbers rather than as a stack of boxes. */
  .sets {
    --set-columns: 2.25rem minmax(0, 1fr) minmax(0, 1fr) 2.75rem;
    display: grid;
    gap: var(--space-2);
  }
  .sets.single {
    --set-columns: 2.25rem minmax(0, 1fr) 2.75rem;
  }
  .set-rows {
    display: grid;
    gap: var(--space-2);
  }
  .set-row {
    display: grid;
    grid-template-columns: var(--set-columns);
    align-items: center;
    gap: var(--space-2);
  }
  .set-head {
    color: var(--muted-foreground);
    font-size: var(--text-caption);
    font-weight: var(--weight-semibold);
    text-align: center;
  }
  .set-number {
    position: relative;
    display: grid;
    place-items: center;
    height: 2.25rem;
    border-radius: 50%;
    color: var(--muted-foreground);
    font-family: var(--font-mono);
    font-size: var(--text-small);
    font-variant-numeric: tabular-nums;
    cursor: pointer;
  }
  .set-number::after,
  .check::after {
    content: '';
    position: absolute;
    inset: -0.25rem;
  }
  .set-number[aria-pressed='true'] {
    background: color-mix(in srgb, var(--warning) 18%, transparent);
    color: var(--foreground);
    font-family: inherit;
    font-weight: var(--weight-semibold);
  }
  .check {
    position: relative;
    display: grid;
    place-items: center;
    justify-self: center;
    width: 2.25rem;
    height: 2.25rem;
    border: 1.5px dashed var(--control-border);
    border-radius: 50%;
    color: color-mix(in srgb, var(--muted-foreground) 45%, transparent);
    cursor: pointer;
    transition:
      background-color var(--transition-control),
      border-color var(--transition-control),
      color var(--transition-control);
  }
  .check[aria-pressed='false'] svg {
    visibility: hidden;
  }
  .check[aria-pressed='true'] {
    border: 1.5px solid var(--primary);
    background: var(--primary);
    color: var(--primary-foreground);
  }
  @media (hover: hover) {
    .check:not(:disabled):hover {
      border-color: var(--primary);
      color: var(--primary);
    }
    .check[aria-pressed='true']:not(:disabled):hover {
      color: var(--primary-foreground);
    }
  }
  .check:focus-visible {
    outline: 2px solid var(--ring);
    outline-offset: 2px;
  }
  .check path {
    stroke-dasharray: 14;
    stroke-width: 2.2;
    stroke-linejoin: round;
  }
  .icon-button {
    position: relative;
    display: grid;
    flex: none;
    place-items: center;
    width: 2.25rem;
    height: 2.25rem;
    border-radius: 50%;
    color: var(--muted-foreground);
    cursor: pointer;
  }
  .icon-button::after {
    content: '';
    position: absolute;
    inset: -0.25rem;
  }
  svg path {
    fill: none;
    stroke: currentColor;
    stroke-width: 1.8;
    stroke-linecap: round;
  }
  @media (hover: hover) {
    .icon-button:not(:disabled):hover,
    .set-number:not(:disabled):hover {
      background: var(--receipt-well);
      color: var(--foreground);
      opacity: 1;
    }
  }
  .link-button {
    color: var(--primary);
    font-size: var(--text-small);
    font-weight: var(--weight-semibold);
    cursor: pointer;
  }
  @media (hover: hover) {
    .link-button:not(:disabled):hover {
      text-decoration: underline;
      text-underline-offset: 3px;
    }
  }
  .set-tools {
    display: flex;
    gap: var(--space-4);
    margin-left: calc(2.25rem + var(--space-2));
  }
  .set-tools .link-button {
    min-height: 2.25rem;
  }
  .link-button.quiet {
    color: var(--muted-foreground);
  }
  .icon-button:focus-visible,
  .set-number:focus-visible,
  .link-button:focus-visible {
    outline: 2px solid var(--ring);
    outline-offset: 2px;
  }
  .add-exercise {
    width: 100%;
  }

  .feel {
    display: grid;
    gap: var(--space-6);
  }
  .form-error {
    color: var(--error);
  }
  .actions {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--space-3);
    padding-top: var(--space-6);
    border-top: 1px solid var(--border);
  }
  .totals {
    flex: 1;
    min-width: max-content;
    color: var(--muted-foreground);
    font-size: var(--text-small);
    font-variant-numeric: tabular-nums;
  }
  @container (max-width: 26rem) {
    .actions > :not(.totals) {
      flex: 1;
    }
    .totals {
      flex-basis: 100%;
    }
  }
  dialog {
    margin: auto;
    width: min(28rem, calc(100vw - var(--space-8)));
    padding: var(--space-6);
    border: 1px solid var(--border);
    border-radius: var(--radius-card);
    background: var(--surface);
    color: var(--foreground);
  }
  dialog::backdrop {
    background: var(--surface-backdrop);
  }
</style>
