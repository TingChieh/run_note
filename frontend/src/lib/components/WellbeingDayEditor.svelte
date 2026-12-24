<script lang="ts">
  import { onMount, tick, untrack } from 'svelte';
  import { page } from '$app/state';
  import { fade } from 'svelte/transition';
  import FeedbackState from './FeedbackState.svelte';
  import SaveBar from './SaveBar.svelte';
  import TimePicker from './TimePicker.svelte';
  import { TONES } from './wellbeing-tones.ts';
  import WellbeingDialog from './WellbeingDialog.svelte';
  import WellbeingScale from './WellbeingScale.svelte';
  import WellbeingSleep from './WellbeingSleep.svelte';
  import WellbeingWakeups from './WellbeingWakeups.svelte';
  import WellbeingTile from './WellbeingTile.svelte';
  import { ActivityError } from '#lib/api/activities.ts';
  import { parseDoseDraft, updateRestoredDraft, type DoseForm } from './wellbeing-drafts.ts';
  import { loginRedirectPending, redirectToLogin } from '#lib/api/auth.ts';
  import {
    clearSessionDraft,
    readSessionDraft,
    registerSessionDraftKeeper,
    saveSessionDraft,
  } from '#lib/session-draft.ts';
  import {
    COMMON_SYMPTOMS,
    COMMON_UNITS,
    RATING_KEYS,
    RATING_LABELS,
    WAKEUPS_MAX,
    answeredCount,
    createDose,
    createSymptom,
    dateLabel,
    deleteDose,
    deleteEntry,
    deleteSymptom,
    doseText,
    draftChanged,
    draftEmpty,
    draftOf,
    emptyDraft,
    instantFromLocal,
    localInput,
    normalizeDraft,
    readDay,
    readMedications,
    readSymptomNames,
    saveEntry,
    sideEffectPlan,
    timeLabel,
    updateDose,
    type DayData,
    type Dose,
    type EntryDraft,
    type Medication,
    type SymptomName,
    type Symptom,
  } from '#lib/api/wellbeing.ts';
  // One day of the journal: state answers (saved together), plus the day's medication (one widget; each dose and its side effects are saved on their own).
  let {
    day,
    onunsaved,
    onchanged,
    onauthrequired,
  }: {
    day: string;
    onunsaved?: (unsaved: boolean) => void;
    onchanged?: () => void;
    onauthrequired?: () => void;
  } = $props();
  const id = $props.id();
  let data = $state<DayData | null>(null),
    loading = $state(true),
    loadError = $state('');
  let draft = $state<EntryDraft>(emptyDraft()),
    base = $state<EntryDraft>(emptyDraft()),
    basedOn = $state<string | null>(null);
  // `staleDraft`: the restored draft was written against a version that has since changed (another tab or device).
  let saving = $state(false),
    saved = $state(''),
    saveError = $state(''),
    conflict = $state(false),
    draftRestored = $state(false),
    staleDraft = $state(false);
  const draftKey = (date: string) => `wellbeing-day:${date}`;
  // A draft keeps the `updated_at` it was edited from, so restoring it after re-login still saves against that
  // version: if the day changed meanwhile the server answers ENTRY_CHANGED instead of being silently overwritten.
  interface StoredDayDraft {
    answers: EntryDraft;
    basedOn: string | null;
  }
  const doseKey = (date: string) => `wellbeing-dose:${date}`;
  function keepDraft() {
    if (!data) return false;
    const userId = page.data.user?.id;
    const keptDay =
      dirty &&
      saveSessionDraft<StoredDayDraft>(draftKey(data.date), userId, {
        answers: { ...draft },
        basedOn,
      });
    // The day and the dose are saved independently, including after a partial side-effect write.
    const keptDose = doseDirty && saveSessionDraft(doseKey(data.date), userId, doseForm);
    return keptDay || keptDose;
  }
  function parseStoredDayDraft(value: unknown): StoredDayDraft | null {
    if (!value || typeof value !== 'object' || Array.isArray(value)) return null;
    const v = value as Record<string, unknown>;
    if (v.basedOn !== null && (typeof v.basedOn !== 'string' || !v.basedOn || v.basedOn.length > 64)) return null;
    const answers = parseWellbeingDraft(v.answers);
    return answers ? { answers, basedOn: v.basedOn } : null;
  }
  function parseWellbeingDraft(value: unknown): EntryDraft | null {
    if (!value || typeof value !== 'object' || Array.isArray(value)) return null;
    const v = value as Record<string, unknown>;
    const validRating = (x: unknown) =>
      x === null || (typeof x === 'number' && Number.isInteger(x) && x >= 0 && x <= 10);
    if (!RATING_KEYS.every((k) => validRating(v[k]))) return null;
    if (
      v.sleep_hours !== null &&
      (typeof v.sleep_hours !== 'number' || !Number.isFinite(v.sleep_hours) || v.sleep_hours < 0 || v.sleep_hours > 24)
    )
      return null;
    if (
      v.sleep_wakeups !== null &&
      (typeof v.sleep_wakeups !== 'number' ||
        !Number.isInteger(v.sleep_wakeups) ||
        v.sleep_wakeups < 0 ||
        v.sleep_wakeups > WAKEUPS_MAX)
    )
      return null;
    if (v.note !== null && (typeof v.note !== 'string' || [...v.note].length > 2000)) return null;
    return {
      mood: v.mood as number | null,
      anxiety: v.anxiety as number | null,
      energy: v.energy as number | null,
      focus: v.focus as number | null,
      functioning: v.functioning as number | null,
      sleep_quality: v.sleep_quality as number | null,
      sleep_hours: v.sleep_hours as number | null,
      sleep_wakeups: v.sleep_wakeups as number | null,
      note: v.note as string | null,
    };
  }
  let doses = $state<Dose[]>([]),
    symptoms = $state<Symptom[]>([]),
    medications = $state<Medication[]>([]),
    symptomNames = $state<SymptomName[]>([]);
  let confirming = $state(''),
    eventError = $state(''),
    eventBusy = $state(false),
    removing = $state(false);
  let disposed = false,
    token = 0;

  let doseForm = $state<DoseForm | null>(null),
    doseSnapshot = '';
  // The dose editor is a modal dialog: open exactly while there is a form. Its content stays for the retract animation, then goes.
  let dialogForm = $state<DoseForm | null>(null);
  $effect(() => {
    if (doseForm) {
      dialogForm = doseForm;
      return;
    }
    if (dialogForm) {
      const timer = setTimeout(() => {
        dialogForm = null;
      }, 400);
      return () => clearTimeout(timer);
    }
  });
  let otherInput = $state<HTMLInputElement>();
  /** "其他药物" widens into a text field in place of the chip. */
  async function openOther(form: DoseForm) {
    form.custom = true;
    form.medicationId = null;
    if (medications.some((m) => m.name === form.name)) form.name = '';
    await tick();
    otherInput?.focus();
  }

  const timezone = $derived(data?.timezone ?? 'Asia/Shanghai');
  const isToday = $derived(!!data && data.date === data.today);
  const dirty = $derived(draftChanged(draft, base));
  const doseDirty = $derived(!!doseForm && JSON.stringify(doseForm) !== doseSnapshot);
  const unsaved = $derived(dirty || doseDirty);
  $effect(() => {
    onunsaved?.(unsaved);
  });
  const progress = $derived(answeredCount(data?.entry ?? null));
  const status = $derived(
    !data
      ? ''
      : !data.entry && !doses.length && !symptoms.length
        ? isToday
          ? '今天还没有记录'
          : '这一天还没有记录'
        : `已记录 ${progress.answered}/${progress.total} 项状态 · ${doses.length} 次服药 · ${symptoms.length} 条副作用`,
  );
  /** One-tap side effects for the dose being written: the ones noted for that medicine first, then the built-in common ones, then the user's own; each once (any case). */
  function effectChoices(form: { medicationId: string | null; name: string; effects?: string[] }) {
    const own = (medications.find((m) => m.id === form.medicationId) ?? known(form.name))?.side_effects ?? [];
    const seen = new Set<string>();
    return [...own, ...COMMON_SYMPTOMS, ...symptomNames.map((item) => item.name), ...(form.effects ?? [])].filter(
      (name) => {
        const key = name.toLowerCase();
        if (seen.has(key)) return false;
        seen.add(key);
        return true;
      },
    );
  }
  function shortcutFailure(cause: unknown) {
    // Shortcuts are optional, but their requests can be the first to notice an expired session.
    if (!disposed && cause instanceof ActivityError && cause.status === 401) fail401();
  }
  let medicationsLoaded = false;
  let listToken = 0;
  // The day and its shortcuts load independently. Only a successful list can confirm a deletion.
  function reconcileMedicine() {
    const form = doseForm;
    if (!form?.medicationId || !medicationsLoaded) return;
    form.custom = !medications.some((med) => med.id === form.medicationId);
    if (form.custom) form.medicationId = null;
  }
  const refreshLists = () => {
    const mine = ++listToken;
    void readMedications()
      .then((list) => {
        if (disposed || mine !== listToken) return;
        medications = list;
        medicationsLoaded = true;
        reconcileMedicine();
      })
      .catch(shortcutFailure);
    void readSymptomNames()
      .then((list) => {
        if (!disposed && mine === listToken) symptomNames = list;
      })
      .catch(shortcutFailure);
  };

  async function load(date: string) {
    const mine = ++token;
    loading = true;
    loadError = '';
    eventError = '';
    saved = '';
    saveError = '';
    conflict = false;
    doseForm = null;
    confirming = '';
    draftRestored = false;
    staleDraft = false;
    try {
      const result = await readDay(date);
      if (disposed || mine !== token) return;
      data = result;
      doses = result.doses;
      symptoms = result.symptoms;
      const dose = readSessionDraft(doseKey(result.date), page.data.user?.id, parseDoseDraft);
      if (dose) {
        if (dose.id && !doses.some((item) => item.id === dose.id)) {
          // A deleted dose must never be silently re-created.
          clearSessionDraft(doseKey(result.date));
          eventError = '原服药记录已删除，无法恢复修改。';
        } else {
          doseSnapshot = '';
          doseForm = dose;
          if (dose.name && !dose.medicationId) doseForm.custom = true;
          reconcileMedicine();
        }
      }
      base = draftOf(result.entry);
      basedOn = result.entry?.updated_at ?? null;
      const restored = readSessionDraft(draftKey(result.date), page.data.user?.id, parseStoredDayDraft);
      if (restored && draftChanged(restored.answers, base)) {
        draft = restored.answers;
        draftRestored = true;
        if (restored.basedOn !== basedOn) {
          basedOn = restored.basedOn;
          staleDraft = true;
        }
      } else {
        if (restored) clearSessionDraft(draftKey(result.date));
        draft = draftOf(result.entry);
      }
    } catch (cause) {
      if (disposed || mine !== token) return;
      if (cause instanceof ActivityError && cause.status === 401) {
        fail401();
        return;
      }
      data = null;
      loadError = cause instanceof Error ? cause.message : '读取失败，请稍后重试';
    } finally {
      if (!disposed && mine === token) loading = false;
    }
  }
  function fail401() {
    disposed = true;
    token++;
    // The page calls our registered keeper synchronously, while the date is still available.
    if (onauthrequired) onauthrequired();
    else if (!loginRedirectPending()) {
      keepDraft();
      redirectToLogin('expired');
    }
    data = null;
  }
  onMount(() => {
    refreshLists();
    const unregister = registerSessionDraftKeeper(keepDraft);
    return () => {
      unregister();
      disposed = true;
      token++;
      data = null;
      draft = emptyDraft();
      doses = [];
      symptoms = [];
      onunsaved?.(false);
    };
  });
  $effect(() => {
    const date = day;
    untrack(() => {
      void load(date);
    });
  });

  async function save(event: SubmitEvent) {
    event.preventDefault();
    if (saving || !data) return;
    const clean = normalizeDraft(draft);
    saveError = '';
    saved = '';
    conflict = false;
    if (draftEmpty(clean)) {
      // A day that already has a dose (or a side effect) needs no state row: emptying the answers just removes it.
      if (!doses.length && !symptoms.length) {
        saveError = '请至少填写一项状态、写点备注或记录一次服药，再保存';
        return;
      }
      saving = true;
      const mine = token;
      try {
        if (data.entry) await deleteEntry(data.date);
        if (disposed || mine !== token) return;
        clearSessionDraft(draftKey(data.date));
        draftRestored = false;
        staleDraft = false;
        data = { ...data, entry: null };
        draft = emptyDraft();
        base = emptyDraft();
        basedOn = null;
        saved = '已保存';
        onchanged?.();
      } catch (cause) {
        if (disposed || mine !== token) return;
        if (cause instanceof ActivityError && cause.status === 401) {
          fail401();
          return;
        }
        saveError = cause instanceof Error ? cause.message : '保存失败，请重试';
      } finally {
        if (!disposed && mine === token) saving = false;
      }
      return;
    }
    if (clean.sleep_hours !== null && (clean.sleep_hours < 0 || clean.sleep_hours > 24)) {
      saveError = '睡眠时长需在 0 到 24 小时之间';
      return;
    }
    saving = true;
    const mine = token;
    try {
      const entry = await saveEntry(data.date, clean, basedOn);
      if (disposed || mine !== token) return;
      clearSessionDraft(draftKey(data.date));
      draftRestored = false;
      staleDraft = false;
      data = { ...data, entry };
      draft = draftOf(entry);
      base = draftOf(entry);
      basedOn = entry.updated_at;
      saved = '已保存';
      onchanged?.();
    } catch (cause) {
      if (disposed || mine !== token) return;
      if (cause instanceof ActivityError && cause.status === 401) {
        fail401();
        return;
      }
      if (cause instanceof ActivityError && cause.code === 'ENTRY_CHANGED') conflict = true;
      saveError = cause instanceof Error ? cause.message : '保存失败，请重试';
    } finally {
      if (!disposed && mine === token) saving = false;
    }
  }
  // Discarding returns to the loaded version, including its `updated_at` (a restored stale draft carried an older one).
  function discard() {
    if (data) clearSessionDraft(draftKey(data.date));
    draftRestored = false;
    staleDraft = false;
    draft = { ...base };
    basedOn = data?.entry?.updated_at ?? null;
    saveError = '';
    saved = '';
    conflict = false;
  }
  async function removeEntry() {
    if (!data?.entry || removing) return;
    if (confirming !== 'entry') {
      confirming = 'entry';
      return;
    }
    removing = true;
    saveError = '';
    const mine = token;
    try {
      await deleteEntry(data.date);
      if (disposed || mine !== token) return;
      clearSessionDraft(draftKey(data.date));
      draftRestored = false;
      staleDraft = false;
      data = { ...data, entry: null };
      draft = emptyDraft();
      base = emptyDraft();
      basedOn = null;
      confirming = '';
      saved = '已删除当天的状态记录';
      onchanged?.();
    } catch (cause) {
      if (disposed || mine !== token) return;
      if (cause instanceof ActivityError && cause.status === 401) {
        fail401();
        return;
      }
      saveError = cause instanceof Error ? cause.message : '删除失败，请重试';
    } finally {
      if (!disposed && mine === token) removing = false;
    }
  }
  const reload = () => {
    void load(day);
  };
  // Loading the latest version replaces what was typed, so the session draft goes too (else it would be restored again).
  const reloadLatest = () => {
    clearSessionDraft(draftKey(data?.date ?? day));
    void load(day);
  };
  const motionMs = (ms: number) =>
    typeof matchMedia === 'function' && matchMedia('(prefers-reduced-motion: reduce)').matches ? 0 : ms;

  /** Keeps one dose's side-effect tags on a single line: the tags that do not fit are hidden whole and a "+N" tag says how many (a lone long tag is cut inside its own pill). */
  function fitTags(node: HTMLElement, _names: string) {
    const fit = () => {
      const tags = [...node.querySelectorAll<HTMLElement>('.tag:not(.more)')],
        more = node.querySelector<HTMLElement>('.more');
      if (!more || !tags.length) return;
      node.dataset.measuring = '';
      for (const tag of tags) tag.hidden = false;
      more.hidden = true;
      const over = () => node.scrollWidth > node.clientWidth + 1;
      if (over()) {
        more.hidden = false;
        let shown = tags.length;
        while (shown > 1) {
          shown--;
          tags[shown].hidden = true;
          more.textContent = `+${tags.length - shown}`;
          if (!over()) break;
        }
        if (shown === 1) more.textContent = `+${tags.length - 1}`;
      }
      delete node.dataset.measuring;
    };
    fit();
    const watch = typeof ResizeObserver === 'function' ? new ResizeObserver(fit) : null;
    watch?.observe(node);
    return {
      update: () => {
        requestAnimationFrame(fit);
      },
      destroy: () => {
        watch?.disconnect();
      },
    };
  }

  // ---- doses ----
  /** The side effects noted for one dose; they are shown in its capsule and edited in its dialog. */
  const effectsOf = (doseId: string) => symptoms.filter((s) => s.dose_id === doseId);
  /** Side effects of earlier days' records that were never tied to a dose (only old data). */
  const loose = $derived(symptoms.filter((s) => s.dose_id === null || !doses.some((d) => d.id === s.dose_id)));
  /** A dose is written for the day being edited, so only its time of day is asked for: now for today, 08:00 for another day. */
  const defaultTime = () => (data && data.date === data.today ? localInput(new Date(), timezone).slice(11) : '08:00');
  function closeDose() {
    if (data) clearSessionDraft(doseKey(data.date));
    doseForm = null;
    eventError = '';
  }
  function openDose(dose?: Dose) {
    const trim = (n: number) => String(+n.toFixed(2));
    doseForm = dose
      ? {
          id: dose.id,
          medicationId: dose.medication_id,
          name: dose.medication_name,
          custom: !medications.some((m) => m.id === dose.medication_id),
          pills: dose.pills === null ? '' : trim(dose.pills),
          byAmount: dose.pills === null,
          // A pill dose with a strength already has an amount: switching to 按剂量 starts from it.
          amount: dose.dose_amount !== null ? String(+dose.dose_amount.toFixed(3)) : '',
          amountUnit: dose.dose_unit || 'mg',
          stale: false,
          time: localInput(dose.taken_at, timezone).slice(11),
          regimen: dose.regimen,
          note: dose.note ?? '',
          effects: effectsOf(dose.id).map((s) => s.symptom),
          other: '',
        }
      : {
          id: null,
          medicationId: null,
          name: '',
          custom: false,
          pills: '',
          byAmount: false,
          amount: '',
          amountUnit: 'mg',
          stale: false,
          time: defaultTime(),
          regimen: 'scheduled',
          note: '',
          effects: [],
          other: '',
        };
    doseSnapshot = JSON.stringify(doseForm);
    eventError = '';
  }
  /** The listed medicine for the typed name (any case); its usual pills and type fill in when nothing was typed yet. */
  const known = (name: string) => medications.find((m) => m.name.toLowerCase() === name.trim().toLowerCase());
  function suggest() {
    if (!doseForm || doseForm.id) return;
    const med = known(doseForm.name);
    doseForm.medicationId = med?.id ?? null;
    if (med && !doseForm.pills && med.default_pills !== null) {
      doseForm.pills = String(med.default_pills);
      doseForm.regimen = med.regimen;
    }
  }
  /** Choosing a listed medicine fills in its name, its usual pills and type (a new dose only). */
  /** The pill count moves in halves (a half is the smallest usual split), never below a half. */
  function bump(form: DoseForm, delta: number) {
    const now = Number(form.pills),
      base = Number.isFinite(now) && now > 0 ? now : delta > 0 ? 0 : 1;
    form.pills = String(+Math.min(1000, Math.max(0.5, Math.round((base + delta) * 2) / 2)).toFixed(2));
  }
  const pillsId = `${id}-pills`;
  /** Restarts the little spring of a chip that was just clicked. */
  /** The chip's fill spreads out from where it was pressed (from the middle when it was reached by keyboard). */
  function pop(event: Event) {
    const el = event.currentTarget as HTMLElement,
      rect = el.getBoundingClientRect();
    const pointer = event instanceof MouseEvent && event.detail > 0 && rect.width > 0 && rect.height > 0;
    el.style.setProperty(
      '--wx',
      pointer ? `${Math.round(Math.min(100, Math.max(0, ((event.clientX - rect.left) / rect.width) * 100)))}%` : '50%',
    );
    el.style.setProperty(
      '--wy',
      pointer ? `${Math.round(Math.min(100, Math.max(0, ((event.clientY - rect.top) / rect.height) * 100)))}%` : '50%',
    );
    el.classList.remove('pop');
    void el.offsetWidth;
    el.classList.add('pop');
  }
  function pickMed(form: DoseForm, med: Medication) {
    form.custom = false;
    form.medicationId = med.id;
    form.name = med.name;
    if (!form.id) {
      form.pills = med.default_pills === null ? '' : String(+med.default_pills.toFixed(2));
      form.regimen = med.regimen;
    }
  }
  const countUnit = (form: { medicationId: string | null; name: string }) =>
    (medications.find((m) => m.id === form.medicationId) ?? known(form.name))?.count_unit ?? '颗';
  /** What the typed pill count comes to in milligrams, from the strength of one pill (display only; the server computes the stored amount). */
  function converted(form: { medicationId: string | null; name: string; pills: string }) {
    const med = medications.find((m) => m.id === form.medicationId) ?? known(form.name),
      pills = Number(form.pills);
    return med && med.strength_amount !== null && Number.isFinite(pills) && pills > 0
      ? `${+(pills * med.strength_amount).toFixed(3)} ${med.strength_unit}`
      : '';
  }
  async function submitDose(event: SubmitEvent) {
    event.preventDefault();
    if (!doseForm || eventBusy || !data) return;
    const form = doseForm,
      pills = Number(form.pills);
    if (!form.name.trim()) {
      eventError = medications.length && !form.custom ? '请先选择药物' : '请填写药物名称';
      return;
    }
    const amount = Number(form.amount),
      amountUnit = form.amountUnit.trim();
    if (
      form.byAmount &&
      (!/^\d+(\.\d{1,3})?$/.test(form.amount.trim()) || amount <= 0 || amount > 100000 || !amountUnit)
    ) {
      eventError = '剂量需大于 0（最多 3 位小数），并填写单位';
      return;
    }
    if (
      !form.byAmount &&
      (!form.pills.trim() ||
        !Number.isFinite(pills) ||
        pills <= 0 ||
        pills > 1000 ||
        !/^\d+(\.\d{1,2})?$/.test(form.pills.trim()))
    ) {
      eventError = `请填写吃了几${countUnit(form)}（大于 0，最多 2 位小数，半${countUnit(form)}填 0.5）`;
      return;
    }
    if (!/^\d{2}:\d{2}$/.test(form.time)) {
      eventError = '请填写服药时间';
      return;
    }
    if (data.date === data.today && form.time > localInput(new Date(), timezone).slice(11)) {
      eventError = '服药时间不能晚于现在';
      return;
    }
    const other = form.other.trim(),
      names = [
        ...form.effects,
        ...(other && !form.effects.some((n) => n.toLowerCase() === other.toLowerCase()) ? [other] : []),
      ];
    if (names.some((name) => [...name].length > 40)) {
      eventError = '副作用名称最多 40 字';
      return;
    }
    eventBusy = true;
    eventError = '';
    const mine = token;
    let doseSaved = false;
    try {
      if (form.stale) {
        await rereadEvents(data.date, mine);
        if (disposed || mine !== token) return;
        form.stale = false;
      }
      const draftDose = {
        medication_name: form.name.trim(),
        medication_id: form.medicationId,
        ...(form.byAmount ? { dose_amount: amount, dose_unit: amountUnit } : { pills }),
        taken_at: instantFromLocal(`${data.date}T${form.time}`, timezone),
        regimen: form.regimen,
        note: form.note.trim() || null,
      };
      const result = form.id ? await updateDose(form.id, draftDose) : await createDose(draftDose);
      if (disposed || mine !== token) return;
      doses = [...doses.filter((d) => d.id !== result.id), result]
        .filter((d) => d.entry_date === data!.date)
        .sort((a, b) => Date.parse(a.taken_at) - Date.parse(b.taken_at));
      doseSaved = true;
      // From here the form edits the saved dose: a retry must not log the intake again, and it keeps the medicine the
      // server linked the dose to.
      const created = form.id === null;
      form.id = result.id;
      form.medicationId = result.medication_id;
      form.name = result.medication_name;
      // Same rule as opening a saved dose: a medicine the list does not show yet (it was just added by name and the list
      // has not been read again) stays in the typed "其他药物" field rather than leaving no choice selected.
      form.custom = !medications.some((m) => m.id === result.medication_id);
      if (created) updateRestoredDraft(doseKey(data.date), page.data.user?.id, form);
      onchanged?.();
      refreshLists();
      // The side effects belong to this dose: the ones no longer ticked are removed, the new ones are added, each on its own.
      const plan = sideEffectPlan(effectsOf(result.id), names);
      for (const symptom of plan.remove) {
        await deleteSymptom(symptom.id).catch((cause) => {
          // Already gone: an earlier answer was lost, or it was removed elsewhere.
          if (!(cause instanceof ActivityError && cause.status === 404)) throw cause;
        });
        if (disposed || mine !== token) return;
        symptoms = symptoms.filter((s) => s.id !== symptom.id);
      }
      for (const name of plan.add) {
        const symptom = await createSymptom({
          entry_date: result.entry_date,
          dose_id: result.id,
          symptom: name,
          onset_at: null,
          duration_minutes: null,
          affects_daily_life: null,
        });
        if (disposed || mine !== token) return;
        symptoms = [...symptoms, symptom];
      }
      closeDose();
      if (plan.remove.length || plan.add.length) onchanged?.();
    } catch (cause) {
      if (disposed || mine !== token) return;
      if (cause instanceof ActivityError && cause.status === 401) {
        fail401();
        return;
      }
      const reason = cause instanceof Error ? cause.message : '保存失败，请重试';
      if (!doseSaved) {
        eventError = reason;
        return;
      }
      // The editor stays as typed. Read the day again so the next save compares against what the server really has.
      let reread = true;
      try {
        await rereadEvents(data!.date, mine);
      } catch (again) {
        if (disposed || mine !== token) return;
        if (again instanceof ActivityError && again.status === 401) {
          fail401();
          return;
        }
        reread = false;
      }
      if (disposed || mine !== token) return;
      form.stale = !reread;
      eventError = `服药记录已保存，但副作用没有全部保存（${reason.replace(/。$/, '')}）。${
        reread ? '已重新读取这一天，请核对后再点“保存修改”。' : '暂时无法重新读取这一天，再次保存前会先重新读取。'
      }`;
      onchanged?.();
    } finally {
      if (!disposed && mine === token) eventBusy = false;
    }
  }
  /** The day's doses and side effects as the server has them; the unsaved state answers are left alone. */
  async function rereadEvents(date: string, mine: number) {
    const fresh = await readDay(date);
    if (disposed || mine !== token) return;
    doses = fresh.doses;
    symptoms = fresh.symptoms;
  }
  async function removeDose(dose: Dose) {
    if (eventBusy) return;
    if (confirming !== dose.id) {
      confirming = dose.id;
      return;
    }
    eventBusy = true;
    eventError = '';
    const mine = token;
    try {
      await deleteDose(dose.id);
      if (disposed || mine !== token) return;
      doses = doses.filter((d) => d.id !== dose.id);
      symptoms = symptoms.filter((s) => s.dose_id !== dose.id);
      confirming = '';
      onchanged?.();
    } catch (cause) {
      if (!disposed && mine === token) {
        if (cause instanceof ActivityError && cause.status === 401) {
          fail401();
          return;
        }
        eventError = cause instanceof Error ? cause.message : '删除失败，请重试';
      }
    } finally {
      if (!disposed && mine === token) eventBusy = false;
    }
  }

  // ---- side effects ----
  async function removeSymptom(symptom: Symptom) {
    if (eventBusy) return;
    if (confirming !== symptom.id) {
      confirming = symptom.id;
      return;
    }
    eventBusy = true;
    eventError = '';
    const mine = token;
    try {
      await deleteSymptom(symptom.id);
      if (disposed || mine !== token) return;
      symptoms = symptoms.filter((s) => s.id !== symptom.id);
      confirming = '';
      onchanged?.();
    } catch (cause) {
      if (!disposed && mine === token) {
        if (cause instanceof ActivityError && cause.status === 401) {
          fail401();
          return;
        }
        eventError = cause instanceof Error ? cause.message : '删除失败，请重试';
      }
    } finally {
      if (!disposed && mine === token) eventBusy = false;
    }
  }
</script>

<div class="editor" data-testid="wellbeing-editor" data-day={day} aria-busy={loading}>
  {#if loading && !data}<FeedbackState kind="loading" title="正在读取这一天的记录…" />{/if}
  {#if loadError}<div data-testid="wellbeing-load-error">
      <FeedbackState kind="error" title={loadError}
        ><button type="button" class="button-secondary" onclick={reload} aria-label="重试读取这一天的记录">重试</button
        ></FeedbackState
      >
    </div>{/if}
  {#if data}
    <!-- The record fades in once it has been read, instead of popping in. -->
    <div class="day-body" in:fade={{ duration: motionMs(240) }}>
      <!-- The day and how much of it is recorded are read aloud (status role), not drawn: the page shows the widgets themselves. -->
      <h2 class="sr-only">{isToday ? '今天' : '日期'} {dateLabel(data.date)}</h2>
      <p class="sr-only" class:done={!!data.entry} role="status" data-testid="wellbeing-status">{status}</p>

      <!-- The day's answers are saved by the bar's button; the form is only its target, so the dose editor below may sit among the widgets (forms cannot nest). -->
      <form id={`${id}-day`} onsubmit={save} aria-busy={saving} novalidate></form>
      {#if draftRestored && !staleDraft}
        <p class="status-strip" role="status" data-testid="wellbeing-draft-restored">
          已恢复登录过期前未保存的草稿，请核对后重新保存。
        </p>
      {/if}
      <div class="stack">
        <section class="widgets" aria-labelledby={`${id}-ratings`}>
          <h3 id={`${id}-ratings`}>今天的状态</h3>
          <!-- One widget per measure, each with its own colour and icon; sleep duration is a wide widget with two dials. -->
          <div class="tiles">
            {#each RATING_KEYS.filter((k) => k !== 'sleep_quality') as key (key)}
              {@const meta = RATING_LABELS[key]}
              <WellbeingScale
                metric={key}
                label={meta.name}
                hint={meta.hint}
                low={meta.low}
                high={meta.high}
                bind:value={draft[key]}
                disabled={saving}
              />
            {/each}
            <WellbeingSleep bind:value={draft.sleep_hours} disabled={saving} />
            <WellbeingScale
              metric="sleep_quality"
              label={RATING_LABELS.sleep_quality.name}
              hint={RATING_LABELS.sleep_quality.hint}
              low={RATING_LABELS.sleep_quality.low}
              high={RATING_LABELS.sleep_quality.high}
              bind:value={draft.sleep_quality}
              disabled={saving}
            />
            <WellbeingWakeups bind:value={draft.sleep_wakeups} disabled={saving} />
            <WellbeingTile metric="dose" title="今天吃的药" testid="wellbeing-doses">
              {#snippet actions()}
                <button
                  type="button"
                  class="icon add-dose"
                  onclick={() => openDose()}
                  data-testid="wellbeing-add-dose"
                  aria-label="添加服药"
                  title="添加服药"
                  ><svg
                    viewBox="0 0 24 24"
                    width="16"
                    height="16"
                    fill="none"
                    stroke="currentColor"
                    stroke-width="2.2"
                    stroke-linecap="round"
                    aria-hidden="true"><path d="M12 5v14M5 12h14" /></svg
                  ></button
                >
              {/snippet}
              <!-- The list grows with the day's doses and the page scrolls; the widget has no scroll box of its own. -->
              <div class="doses" role="group" aria-label="今天的服药与副作用记录" data-testid="wellbeing-dose-list">
                {#if doses.length}
                  <ul class="rows">
                    {#each doses as dose (dose.id)}
                      {@const unit = medications.find((m) => m.id === dose.medication_id)?.count_unit ?? '颗'}
                      <li
                        class="row-item"
                        class:with-effects={effectsOf(dose.id).length > 0}
                        data-testid="wellbeing-dose"
                      >
                        <!-- Read aloud as one sentence; the columns beside it are for the eyes. -->
                        <span class="sr-only"
                          >{dose.medication_name} · {doseText(dose, unit)} · {dose.regimen === 'scheduled'
                            ? '常规'
                            : '按需'} · {timeLabel(dose.taken_at, timezone)}{#if dose.note}
                            · {dose.note}{/if}{#if effectsOf(dose.id).length}
                            · 副作用：{effectsOf(dose.id)
                              .map((s) => s.symptom)
                              .join('、')}{/if}</span
                        >
                        <div class="dose" aria-hidden="true">
                          <div class="main">
                            <p class="line1">
                              <strong>{dose.medication_name}</strong>
                              <span class="amount"
                                >{dose.pills !== null
                                  ? `${+dose.pills.toFixed(2)} ${unit}`
                                  : `${dose.dose_amount} ${dose.dose_unit}`}</span
                              >
                            </p>
                            <p class="line2">
                              <span class="time">{timeLabel(dose.taken_at, timezone)}</span> · {#if dose.pills !== null && dose.dose_amount !== null}{+dose.dose_amount.toFixed(
                                  3,
                                )}
                                {dose.dose_unit} ·
                              {/if}{dose.regimen === 'scheduled' ? '常规' : '按需'}{#if dose.note}
                                · {dose.note}{/if}
                            </p>
                            {#if effectsOf(dose.id).length}<p
                                class="line3"
                                data-testid="wellbeing-symptoms"
                                use:fitTags={effectsOf(dose.id)
                                  .map((s) => s.symptom)
                                  .join('、')}
                                title={effectsOf(dose.id)
                                  .map((s) => s.symptom)
                                  .join('、')}
                              >
                                {#each effectsOf(dose.id) as symptom (symptom.id)}<span
                                    class="tag"
                                    data-testid="wellbeing-symptom">{symptom.symptom}</span
                                  >{/each}<span class="tag more" data-testid="wellbeing-symptom-more" hidden></span>
                              </p>{/if}
                          </div>
                        </div>
                        <div class="row-actions">
                          {#if confirming === dose.id}
                            <button
                              type="button"
                              class="mini danger-fill"
                              disabled={eventBusy}
                              onclick={() => {
                                void removeDose(dose);
                              }}
                              aria-label={`确认删除 ${dose.medication_name} 服药记录`}>确认删除</button
                            >
                            <button
                              type="button"
                              class="mini"
                              onclick={() => {
                                confirming = '';
                              }}
                              aria-label="取消删除">取消</button
                            >
                          {:else}
                            <button
                              type="button"
                              class="icon"
                              disabled={eventBusy}
                              onclick={() => openDose(dose)}
                              aria-label={`编辑 ${dose.medication_name} 服药记录`}
                              title="编辑"
                              ><svg
                                viewBox="0 0 24 24"
                                width="13"
                                height="13"
                                fill="none"
                                stroke="currentColor"
                                stroke-width="2"
                                stroke-linecap="round"
                                stroke-linejoin="round"
                                aria-hidden="true"><path d="M12 20h9M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4z" /></svg
                              ></button
                            >
                            <button
                              type="button"
                              class="icon danger"
                              disabled={eventBusy}
                              onclick={() => {
                                void removeDose(dose);
                              }}
                              aria-label={`删除 ${dose.medication_name} 服药记录`}
                              title="删除"
                              ><svg
                                viewBox="0 0 24 24"
                                width="13"
                                height="13"
                                fill="none"
                                stroke="currentColor"
                                stroke-width="2"
                                stroke-linecap="round"
                                stroke-linejoin="round"
                                aria-hidden="true"><path d="M4 7h16M10 11v6M14 11v6M6 7l1 13h10l1-13M9 7V4h6v3" /></svg
                              ></button
                            >
                          {/if}
                        </div>
                      </li>
                    {/each}
                  </ul>
                {:else}<p class="empty">这一天还没有服药记录，点标题右边的 + 添加。</p>{/if}
                {#if loose.length}
                  <ul class="effects" aria-label="没有关联到某次服药的副作用" data-testid="wellbeing-loose-symptoms">
                    {#each loose as symptom (symptom.id)}
                      <li class="effect" data-testid="wellbeing-loose-symptom">
                        <span>{symptom.symptom}</span>
                        {#if confirming === symptom.id}
                          <button
                            type="button"
                            class="mini danger-fill"
                            disabled={eventBusy}
                            onclick={() => {
                              void removeSymptom(symptom);
                            }}
                            aria-label={`确认删除 ${symptom.symptom} 记录`}>确认删除</button
                          >
                          <button
                            type="button"
                            class="mini"
                            onclick={() => {
                              confirming = '';
                            }}
                            aria-label="取消删除">取消</button
                          >
                        {:else}
                          <button
                            type="button"
                            class="icon danger"
                            disabled={eventBusy}
                            onclick={() => {
                              void removeSymptom(symptom);
                            }}
                            aria-label={`删除 ${symptom.symptom} 记录`}
                            title="删除"
                            ><svg
                              viewBox="0 0 16 16"
                              width="10"
                              height="10"
                              fill="none"
                              stroke="currentColor"
                              stroke-width="1.8"
                              stroke-linecap="round"
                              aria-hidden="true"><path d="m4 4 8 8M12 4l-8 8" /></svg
                            ></button
                          >
                        {/if}
                      </li>
                    {/each}
                  </ul>
                {/if}
              </div>
            </WellbeingTile>
            <div class="note">
              <WellbeingTile metric="note" title="当日备注" subtitle="仅自己可见">
                <textarea
                  class="text-field"
                  rows="5"
                  maxlength="2000"
                  name="note"
                  disabled={saving}
                  placeholder="写点什么……"
                  aria-label="当日备注"
                  aria-describedby={`${id}-note-count`}
                  value={draft.note ?? ''}
                  oninput={(event) => {
                    draft.note = event.currentTarget.value === '' ? null : event.currentTarget.value;
                  }}></textarea>
                <span id={`${id}-note-count`} class="count">{(draft.note ?? '').length}/2000</span>
              </WellbeingTile>
            </div>
          </div>
        </section>
      </div>

      <!-- Medication: ONE widget (in the grid, just before the note) holds the day's doses and side effects. Editing happens in place, inside the same widget. -->
      {#snippet doseEditor(form: DoseForm)}
        <form
          class="subform dialog-form"
          onsubmit={submitDose}
          aria-label={form.id ? '编辑服药记录' : '添加服药记录'}
          novalidate
          data-testid="wellbeing-dose-form"
        >
          {#if medications.length}
            <section class="part">
              <fieldset class="chips" disabled={eventBusy} data-testid="wellbeing-dose-meds">
                <legend>选择药物</legend>
                {#each medications as med (med.id)}
                  <button
                    type="button"
                    class="chip-button"
                    data-date={med.id}
                    aria-pressed={!form.custom && form.medicationId === med.id}
                    onclick={(event) => {
                      pop(event);
                      pickMed(form, med);
                    }}>{med.name}</button
                  >
                {/each}
                <span class="other" class:open={form.custom}>
                  <button
                    type="button"
                    class="chip-button add"
                    data-date="other"
                    inert={form.custom}
                    onclick={() => {
                      void openOther(form);
                    }}>其他药物</button
                  >
                  <input
                    bind:this={otherInput}
                    class="text-field other-input"
                    name="medication_name"
                    aria-label="药物名称"
                    placeholder="药物名称"
                    maxlength="80"
                    bind:value={form.name}
                    onchange={suggest}
                    onblur={() => {
                      if (!form.name.trim()) form.custom = false;
                    }}
                    disabled={eventBusy}
                    inert={!form.custom}
                    required
                    autocomplete="off"
                  />
                </span>
              </fieldset>
            </section>
          {:else}
            <div class="part">
              <p class="hint">还没有药物清单？到“药物”标签里添加一次，之后这里点选就行；现在可以直接输入药名。</p>
              <label class="field"
                >药物名称<input
                  class="text-field"
                  name="medication_name"
                  maxlength="80"
                  bind:value={form.name}
                  onchange={suggest}
                  disabled={eventBusy}
                  required
                  autocomplete="off"
                /></label
              >
            </div>
          {/if}
          <!-- How much and when: the pill count with its + and − (in halves) beside the time, then the kind as a two-way switch. -->
          <div class="part">
            <div class="settings-tabs seg" role="group" aria-label="记录方式" data-lens="fixed">
              <button
                type="button"
                aria-pressed={!form.byAmount}
                disabled={eventBusy}
                onclick={() => {
                  form.byAmount = false;
                }}>按{countUnit(form)}数</button
              >
              <button
                type="button"
                aria-pressed={form.byAmount}
                disabled={eventBusy}
                onclick={() => {
                  form.byAmount = true;
                }}>按剂量</button
              >
            </div>
            <div class="pair">
              {#if form.byAmount}
                <div class="amount-fields">
                  <label class="field"
                    >剂量<input
                      class="text-field"
                      name="dose_amount"
                      inputmode="decimal"
                      bind:value={form.amount}
                      disabled={eventBusy}
                      required
                      autocomplete="off"
                    /></label
                  >
                  <label class="field"
                    >单位<input
                      class="text-field"
                      name="dose_unit"
                      maxlength="16"
                      list={`${id}-units`}
                      bind:value={form.amountUnit}
                      disabled={eventBusy}
                      required
                      autocomplete="off"
                    /></label
                  >
                  <datalist id={`${id}-units`}
                    >{#each COMMON_UNITS as unit (unit)}<option value={unit}></option>{/each}</datalist
                  >
                </div>
              {:else}
                <div class="field">
                  <label for={pillsId}
                    >吃了几{countUnit(form)}<span class="dim" data-testid="wellbeing-dose-converted"
                      >{#if converted(form)}
                        · 约合 {converted(form)}{/if}</span
                    ></label
                  >
                  <div class="stepper">
                    <button
                      type="button"
                      class="step"
                      data-date="less"
                      aria-label={`少半${countUnit(form)}`}
                      disabled={eventBusy}
                      onclick={() => bump(form, -0.5)}>−</button
                    >
                    <input
                      id={pillsId}
                      class="text-field"
                      name="pills"
                      inputmode="decimal"
                      bind:value={form.pills}
                      disabled={eventBusy}
                      required
                      placeholder={`半${countUnit(form)}填 0.5`}
                      autocomplete="off"
                    />
                    <button
                      type="button"
                      class="step"
                      data-date="more"
                      aria-label={`多半${countUnit(form)}`}
                      disabled={eventBusy}
                      onclick={() => bump(form, 0.5)}>＋</button
                    >
                  </div>
                </div>
              {/if}
              <div class="field">
                <TimePicker
                  label="实际服药时间"
                  bind:value={form.time}
                  max={data && data.date === data.today ? localInput(new Date(), timezone).slice(11) : ''}
                  now={data && data.date === data.today ? localInput(new Date(), timezone).slice(11) : '08:00'}
                  disabled={eventBusy}
                  required
                />
              </div>
            </div>
            {#if form.byAmount}<p class="hint">按剂量记录不扣库存。</p>{/if}
            <!-- The kind of dose: a two-way switch with the app's glass lens, which glides to the one chosen, follows the pointer over it and swells when pressed (the same as the range switches). -->
            <div class="settings-tabs seg" role="group" aria-label="类型" data-lens="fixed">
              <button
                type="button"
                aria-pressed={form.regimen === 'scheduled'}
                disabled={eventBusy}
                onclick={() => {
                  form.regimen = 'scheduled';
                }}>常规用药</button
              >
              <button
                type="button"
                aria-pressed={form.regimen === 'as_needed'}
                disabled={eventBusy}
                onclick={() => {
                  form.regimen = 'as_needed';
                }}>按需用药</button
              >
            </div>
          </div>
          <section class="part">
            <fieldset class="chips" disabled={eventBusy} data-testid="wellbeing-effect-chips">
              <legend>副作用（可选，点选）</legend>
              {#each effectChoices(form) as name (name)}
                <button
                  type="button"
                  class="chip-button"
                  data-date={name}
                  aria-pressed={form.effects.includes(name)}
                  onclick={(event) => {
                    pop(event);
                    form.effects = form.effects.includes(name)
                      ? form.effects.filter((n) => n !== name)
                      : [...form.effects, name];
                  }}>{name}</button
                >
              {/each}
              <input
                class="effect-other"
                name="other_effect"
                aria-label="其他副作用（可选）"
                placeholder="＋ 其他"
                maxlength="40"
                bind:value={form.other}
                disabled={eventBusy}
                autocomplete="off"
              />
            </fieldset>
          </section>
          <label class="part field"
            >备注（可选）<input
              class="text-field"
              name="note"
              maxlength="500"
              placeholder="例如：饭后服用"
              bind:value={form.note}
              disabled={eventBusy}
            /></label
          >
          <div class="dialog-actions foot">
            <button type="button" class="button-secondary" disabled={eventBusy} onclick={closeDose}>取消</button>
            <button type="submit" class="button-primary" disabled={eventBusy}
              >{eventBusy ? '保存中…' : form.id ? '保存修改' : '保存服药'}</button
            >
          </div>
        </form>
      {/snippet}
      <WellbeingDialog
        open={!!doseForm}
        labelledby={`${id}-dose-title`}
        busy={eventBusy}
        onclose={() => {
          if (doseForm) closeDose();
        }}
      >
        {#if dialogForm}
          <header class="dlg-head">
            <span class="dlg-badge" aria-hidden="true"
              ><svg
                viewBox="0 0 24 24"
                width="22"
                height="22"
                fill="none"
                stroke="currentColor"
                stroke-width="1.8"
                stroke-linecap="round"
                stroke-linejoin="round"><path d={TONES.dose.icon} /></svg
              ></span
            >
            <div>
              <h2 id={`${id}-dose-title`} class="dialog-title">{dialogForm.id ? '编辑服药记录' : '添加服药记录'}</h2>
              <p class="dlg-day">记在 {data ? dateLabel(data.date) : ''}，只需选时间</p>
            </div>
          </header>
          {@render doseEditor(dialogForm)}
          {#if eventError}<div data-testid="wellbeing-event-error">
              <FeedbackState kind="error" title={eventError} />
            </div>{/if}
        {/if}
      </WellbeingDialog>
      {#if eventError && !doseForm}<div data-testid="wellbeing-event-error">
          <FeedbackState kind="error" title={eventError} />
        </div>{/if}

      {#if conflict || staleDraft}
        <div data-testid="wellbeing-conflict">
          <FeedbackState
            kind="error"
            title={conflict
              ? '这一天的记录已在其他页面或设备更新，为避免覆盖，没有保存。'
              : '已恢复登录过期前的草稿，但这一天的记录已在其他页面或设备更新，草稿不会覆盖它。'}
          >
            <p>点击“重新读取”会载入最新内容，你刚才填写的状态会被替换；需要的话请先把内容复制下来。</p>
            <button type="button" class="button-secondary" onclick={reloadLatest}>重新读取</button>
          </FeedbackState>
        </div>
      {/if}
      {#if data.entry}
        <p class="remove-row">
          <button
            type="button"
            class="button-secondary danger"
            disabled={removing || saving}
            onclick={() => {
              void removeEntry();
            }}
            data-testid="wellbeing-delete-entry"
            >{confirming === 'entry' ? '确认删除当天状态记录' : '删除当天状态记录'}</button
          >{#if confirming === 'entry'}<button
              type="button"
              class="link"
              onclick={() => {
                confirming = '';
              }}>取消</button
            >{/if}<span class="hint">只删除上方的状态评分、睡眠与备注，服药和副作用保留。</span>
        </p>
      {/if}
      <SaveBar
        glass
        form={`${id}-day`}
        {dirty}
        busy={saving}
        message={saved}
        error={conflict ? '' : saveError}
        label={isToday ? '保存今日状态' : '保存这一天'}
        ondiscard={discard}
      />
    </div>
  {/if}
</div>

<style>
  .editor,
  .stack,
  .day-body {
    display: grid;
    gap: var(--space-3);
    min-width: 0;
  }
  /* The save bar is as wide as one widget column (the same breakpoints as the grid below), so it lines up with the last column of widgets. */
  .editor {
    --save-min: 100%;
  }
  @media (min-width: 480px) {
    .editor {
      --save-min: calc((100% - var(--space-3)) / 2);
    }
  }
  @media (min-width: 900px) {
    .editor {
      --save-min: calc((100% - 2 * var(--space-4)) / 3);
    }
  }
  h2 {
    font-size: var(--text-section);
    font-weight: var(--weight-semibold);
    letter-spacing: 0;
  }
  h3 {
    font-size: var(--text-body);
    font-weight: var(--weight-semibold);
    letter-spacing: 0;
  }
  .hint {
    color: var(--muted-foreground);
    font-size: var(--text-small);
    line-height: var(--line-height-body);
  }
  /* The widgets stand on the page by themselves, with only a small heading; no box around the group. */
  .widgets {
    display: grid;
    gap: var(--space-2);
    min-width: 0;
  }
  .widgets h3 {
    position: absolute;
    width: 1px;
    height: 1px;
    overflow: hidden;
    clip-path: inset(50%);
    white-space: nowrap;
  }
  /* The note is a widget of the same size as the others; its box fills the card. */
  /* The medication widget: a list of rows (time, medicine, amount, type), edited in place. */
  .rows,
  .effects {
    display: grid;
    gap: var(--space-2);
    margin: 0;
    padding: 0;
    list-style: none;
  }
  /* The medication widget lists its doses from the top down, each one a capsule: a tinted pill with the time, medicine, amount and type, and the edit and delete buttons at its end. */
  .tiles :global([data-metric='dose']) {
    align-content: start;
  }
  .doses {
    display: grid;
    align-content: start;
    gap: var(--space-2);
    min-width: 0;
  }
  .row-item {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-2);
    min-width: 0;
    padding: var(--space-1) var(--space-1) var(--space-1) var(--space-4);
    border: 1px solid color-mix(in srgb, var(--tone) 40%, var(--border));
    border-radius: var(--radius-pill);
    background: color-mix(in srgb, var(--tone) 14%, var(--surface));
  }
  /* Time, then the medicine and amount on one line and the details beneath, each cut with an ellipsis rather than wrapping: the capsule stays slim in a narrow widget. */
  .dose {
    display: grid;
    flex: 1;
    min-width: 0;
  }
  .dose .time {
    color: var(--tone);
    font-weight: var(--weight-bold);
    font-variant-numeric: tabular-nums;
  }
  .dose .main {
    display: grid;
    min-width: 0;
    line-height: var(--line-height-heading);
  }
  .dose .main p {
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .dose .line1 strong {
    font-size: var(--text-body);
    font-weight: var(--weight-semibold);
  }
  .dose .line1 .amount {
    font-size: var(--text-body);
    font-variant-numeric: tabular-nums;
  }
  .dose .line2 {
    color: var(--muted-foreground);
    font-size: var(--text-caption);
  }
  /* The side effects noted for this dose, in the capsule under it, in the side-effect colour. */
  /* One row of tags: the whole tags that fit, then "+N"; only the first may shrink (and be cut) when even one does not fit. */
  .dose .main p.line3 {
    display: flex;
    gap: var(--space-1);
    margin-top: var(--space-1);
  }
  .dose .tag {
    flex: none;
  }
  .dose .line3:not([data-measuring]) .tag:first-child {
    flex: 0 1 auto;
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  /* A capsule with side effects is taller, so it is a rounded card-shaped capsule with more room before the text, not a full pill whose curve crowds it. */
  .row-item.with-effects {
    padding-block: var(--space-2);
    padding-left: calc(var(--space-4) + var(--space-1));
    border-radius: var(--radius-card);
  }
  .dose .tag {
    padding: 0 var(--space-2);
    border-radius: var(--radius-tag);
    background: color-mix(in srgb, var(--well-effect) 16%, var(--surface));
    color: var(--well-effect);
    font-size: var(--text-caption);
    font-weight: var(--weight-semibold);
  }
  .row-item .icon,
  .row-item .mini {
    height: 2rem;
  }
  .row-item .icon {
    width: 2rem;
  }
  .row-actions {
    display: flex;
    flex: none;
    align-items: center;
    gap: var(--space-1);
  }
  .effects {
    padding-top: var(--space-2);
    border-top: 1px solid var(--border);
  }
  .effect {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-2);
    font-size: var(--text-small);
  }
  /* The small round + beside the widget's name; its hit area is padded out to a finger. */
  .add-dose {
    color: var(--tone);
  }
  .icon,
  .mini {
    display: grid;
    place-items: center;
    position: relative;
    min-height: 0;
    height: 2.25rem;
    padding: 0;
    border: 1px solid var(--border);
    border-radius: var(--radius-pill);
    background: var(--surface);
    color: var(--muted-foreground);
    cursor: pointer;
  }
  .icon {
    width: 2.25rem;
  }
  .icon::after,
  .mini::after {
    content: '';
    position: absolute;
    inset: -0.25rem;
  }
  .mini {
    padding-inline: var(--space-2);
    font-size: var(--text-caption);
  }
  .icon.danger:hover,
  .icon.danger:focus-visible {
    color: var(--error);
  }
  .danger-fill {
    border-color: var(--error);
    background: var(--error);
    color: var(--surface);
  }
  .icon:focus-visible,
  .mini:focus-visible {
    outline: 2px solid var(--ring);
    outline-offset: 1px;
  }
  .tiles .note {
    min-width: 0;
    display: grid;
  }
  .tiles .note :global(.body) {
    grid-template-rows: 1fr auto;
    height: 100%;
  }
  .tiles .note textarea {
    min-height: 10rem;
    height: 100%;
    resize: none;
  }
  .tiles .count {
    justify-self: end;
    color: var(--muted-foreground);
    font-size: var(--text-caption);
    font-variant-numeric: tabular-nums;
  }
  /* Three widgets to a row, always: each is wide enough for its dial, whatever the screen. Narrower screens drop to two, then one. */
  .tiles {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: var(--space-3);
  }
  @media (min-width: 480px) {
    .tiles {
      grid-template-columns: repeat(2, minmax(0, 1fr));
    }
  }
  @media (min-width: 900px) {
    .tiles {
      grid-template-columns: repeat(3, minmax(0, 1fr));
      gap: var(--space-4);
    }
  }
  /* Ten widgets fill three rows of three and leave one over: at three columns the note takes that last row by itself, as wide as the form. */
  @media (min-width: 900px) {
    .tiles .note {
      grid-column: 1 / -1;
    }
  }
  .field {
    display: grid;
    gap: var(--space-1);
    min-width: 0;
    font-size: var(--text-small);
    font-weight: var(--weight-semibold);
  }
  .link {
    padding: 0;
    border: 0;
    background: none;
    color: var(--primary);
    font-size: var(--text-small);
    text-decoration: underline;
    cursor: pointer;
  }
  .empty {
    color: var(--muted-foreground);
    font-size: var(--text-small);
  }
  /* "其他药物" widens to the right into a text field where the chip stood, and shrinks back into the chip. */
  .other {
    display: inline-grid;
    width: 5.75rem;
    max-width: 100%;
    transition: width var(--motion-popover-exit-duration) var(--motion-popover-exit-ease);
  }
  .other.open {
    width: 13rem;
    transition-duration: var(--motion-popover-enter-duration);
    transition-timing-function: var(--motion-popover-enter-ease);
  }
  .other > * {
    grid-area: 1 / 1;
    min-width: 0;
    transition: opacity 160ms ease;
  }
  .other > .chip-button {
    width: 100%;
    padding-inline: 0;
  }
  /* Opened, the field keeps the chip's shape: a pill, not a rectangle. */
  .other > .other-input {
    min-height: 2.5rem;
    padding-inline: var(--space-3);
    border-radius: var(--radius-pill);
  }
  .other:not(.open) > .other-input,
  .other.open > .chip-button {
    opacity: 0;
    pointer-events: none;
  }
  @media (prefers-reduced-motion: reduce) {
    .other,
    .other > * {
      transition: none;
    }
  }
  .dlg-head {
    display: flex;
    align-items: center;
    gap: var(--space-3);
    margin-bottom: var(--space-4);
  }
  /* The same round badge as the medication widgets. */
  .dlg-badge {
    display: grid;
    place-items: center;
    flex: none;
    width: 3rem;
    height: 3rem;
    border-radius: 50%;
    background: color-mix(in srgb, var(--well-dose) 62%, white);
    color: var(--sport-ink, #20332b);
  }
  .dialog-title {
    font-size: var(--text-section);
    font-weight: var(--weight-semibold);
    line-height: var(--line-height-heading);
  }
  .dlg-day {
    color: var(--muted-foreground);
    font-size: var(--text-small);
  }
  .subform.dialog-form {
    display: grid;
    gap: var(--space-4);
    padding: 0;
    border: 0;
    background: none;
  }
  /* Each part of the form is a block of its own with a small caption, set apart by a thin rule. */
  .dialog-form fieldset {
    margin: 0;
    padding: 0;
    border: 0;
    min-width: 0;
  }
  .dialog-form .part {
    display: grid;
    gap: var(--space-3);
  }
  .dialog-form .part + .part {
    padding-top: var(--space-4);
    border-top: 1px solid var(--border);
  }
  .dialog-form legend,
  .dialog-form .field > label {
    padding: 0;
    margin-bottom: var(--space-2);
    color: var(--muted-foreground);
    font-size: var(--text-small);
    font-weight: var(--weight-medium);
  }
  .dialog-form .field {
    display: grid;
    align-content: start;
    gap: 0;
  }
  /* All the captions alike: the time picker's own label and the note's, like the others. */
  .dialog-form .field :global(.time-field > label),
  .dialog-form label.field {
    color: var(--muted-foreground);
    font-size: var(--text-small);
    font-weight: var(--weight-medium);
  }
  .dialog-form .field :global(.time-field) {
    gap: var(--space-2);
  }
  .dialog-form label.field {
    gap: var(--space-2);
  }
  .amount-fields {
    display: grid;
    grid-template-columns: minmax(0, 3fr) minmax(0, 2fr);
    align-content: start;
    gap: var(--space-3);
    min-width: 0;
  }
  .pair {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: var(--space-3) var(--space-4);
    align-items: start;
  }
  @media (max-width: 479px) {
    .pair {
      grid-template-columns: minmax(0, 1fr);
    }
  }
  /* The pill count: a − and a + (in halves) either side of the number. */
  .stepper {
    display: grid;
    grid-template-columns: 2.75rem minmax(0, 1fr) 2.75rem;
    align-items: stretch;
    border: 1px solid var(--control-border);
    border-radius: var(--radius-control);
    background: var(--surface);
  }
  /* As in DatePicker: the outline is drawn inside the 44px of the field. */
  .stepper > :global(*) {
    margin-block: -1px;
  }
  .stepper:focus-within {
    border-color: var(--control-accent);
  }
  .stepper .text-field {
    min-width: 0;
    border: 0;
    border-radius: 0;
    background: transparent;
    text-align: center;
    font-size: var(--text-body);
    font-weight: var(--weight-semibold);
    font-variant-numeric: tabular-nums;
    box-shadow: none;
  }
  .stepper .step {
    display: grid;
    place-items: center;
    min-height: 2.75rem;
    padding: 0;
    border: 0;
    border-radius: var(--radius-control);
    background-color: transparent;
    color: var(--control-accent);
    font-size: var(--text-card);
    font-weight: var(--weight-bold);
    cursor: pointer;
  }
  .stepper .step[data-date] {
    background-image: none !important;
    box-shadow: none !important;
  }
  @media (hover: hover) {
    .stepper .step:not(:disabled):hover {
      background-color: var(--control-accent-soft);
    }
  }
  .stepper .step:disabled {
    opacity: 0.4;
    cursor: not-allowed;
  }
  .stepper .step:focus-visible {
    outline: 2px solid var(--ring);
    outline-offset: -2px;
  }
  /* The kind of dose is the app's range switch (.settings-tabs) stretched across the form; its glass lens does the rest. */
  .dialog-form .seg {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    width: 100%;
    max-width: none;
    margin-top: 0;
    background: var(--muted);
  }
  .dialog-form .seg > button {
    justify-content: center;
    color: var(--muted-foreground);
  }
  /* With the glass lens, the chosen label stays dark when the lens moves away under the pointer (the lens carries the white copy); white only when there is no lens. */
  .dialog-form .seg:not(:global(.rn-liquid-navigation)) > button[aria-pressed='true'] {
    color: var(--primary-foreground);
  }
  /* The lens carries a copy of each label; with the buttons stretched, the copies are centred like the buttons' own text. */
  .dialog-form .seg :global(.rn-moving-label) {
    justify-content: center;
  }
  /* "其他药物" and "其他副作用" are open-ended, so they are dashed. */
  .chip-button.add {
    border-style: dashed;
    color: var(--muted-foreground);
  }
  .effect-other {
    flex: 0 1 auto;
    width: 6.5rem;
    min-height: 2.5rem;
    padding: 0 var(--space-3);
    border: 1px dashed var(--border);
    border-radius: var(--radius-pill);
    background: transparent;
    color: var(--foreground);
    font-size: var(--text-small);
    transition:
      width 0.26s var(--ease-standard),
      border-color 0.2s ease;
  }
  .effect-other::placeholder {
    color: var(--muted-foreground);
  }
  .effect-other:focus {
    width: 11rem;
    border-style: solid;
    border-color: var(--control-accent);
    outline: none;
  }
  .foot {
    margin-top: var(--space-1);
    padding-top: var(--space-4);
    border-top: 1px solid var(--border);
  }
  .subform {
    display: grid;
    gap: var(--space-3);
    padding: var(--space-3);
    border: 1px solid var(--border);
    border-radius: var(--radius-well);
    background: var(--muted);
  }
  .chips {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-2);
    margin: 0;
    padding: 0;
    border: 0;
  }
  .chips legend {
    width: 100%;
    margin-bottom: var(--space-2);
    font-size: var(--text-small);
    font-weight: var(--weight-semibold);
  }
  /* A chip that is chosen is a solid fill with white text and a tick, so it reads apart from the white ones at a glance. The chips carry data-date, which keeps liquid glass off them (as for calendar days): its material would paint over the fill and leave only green text.
     Choosing is animated: the fill runs in from the left (a layer of its own, because liquid glass keeps the button's own background-image), the tick opens up and pops, and the whole chip gives a little spring; pressing it dips. */
  .chip-button {
    position: relative;
    isolation: isolate;
    display: inline-flex;
    align-items: center;
    justify-content: center;
    min-height: 2.5rem;
    padding: 0 var(--space-3);
    border: 1px solid var(--border);
    border-radius: var(--radius-pill);
    background-color: transparent;
    font-size: var(--text-small);
    cursor: pointer;
    transition:
      color 0.14s ease 0.1s,
      border-color 0.22s ease,
      scale 0.18s ease;
  }
  /* The chip's own background is transparent and the fill reaches under the border: otherwise a thin pale rim shows where the fill meets the border. */
  /* The fill is always the whole pill; a circle growing from the pressed point reveals it, so nothing sticks out past the rounded outline. 150% reaches the far corner from any point.
     Only the radius is animated (a registered property): the centre is simply where it was pressed, so it never glides over from the last press. */
  @property --chip-reach {
    syntax: '<percentage>';
    inherits: false;
    initial-value: 0%;
  }
  .chip-button::after {
    content: '';
    position: absolute;
    inset: -1px;
    z-index: -1;
    border-radius: inherit;
    background: var(--primary);
    --chip-reach: 0%;
    clip-path: circle(var(--chip-reach) at var(--wx, 50%) var(--wy, 50%));
    transition: --chip-reach 0.4s var(--ease-standard);
  }
  /* The global sheen on every button[data-date] (a gradient and inset highlights) is switched off: the chips are flat. */
  .chip-button[data-date] {
    background-image: none !important;
    box-shadow: none !important;
  }
  .chip-button:active {
    scale: 0.94;
  }
  .chip-button[aria-pressed='true'] {
    border-color: var(--primary);
    color: var(--primary-foreground);
    font-weight: var(--weight-semibold);
  }
  .chip-button[aria-pressed='true']::after {
    --chip-reach: 150%;
  }
  /* The tick is decoration: the empty alt text after the slash keeps it out of the button's accessible name ("pressed" already says it). It is always there, closed to no width until the chip is chosen. */
  .chip-button::before {
    content: '✓';
    content: '✓' / '';
    display: inline-block;
    width: 0;
    margin-right: 0;
    overflow: hidden;
    opacity: 0;
    transform: scale(0.3) rotate(-30deg);
    font-weight: var(--weight-bold);
    transition:
      width 0.3s var(--ease-standard),
      margin-right 0.3s var(--ease-standard),
      opacity 0.2s ease,
      transform 0.38s var(--ease-spring);
  }
  .chip-button[aria-pressed='true']::before {
    width: 1em;
    margin-right: var(--space-1);
    opacity: 1;
    transform: none;
  }
  .chip-button:global(.pop) {
    animation: chip-pop 0.42s var(--ease-spring);
  }
  @keyframes chip-pop {
    0% {
      scale: 0.9;
    }
    55% {
      scale: 1.07;
    }
    100% {
      scale: 1;
    }
  }
  @media (prefers-reduced-motion: reduce) {
    .chip-button,
    .chip-button::before,
    .chip-button::after {
      transition: none;
    }
    .chip-button:global(.pop) {
      animation: none;
    }
    .chip-button:active {
      scale: 1;
    }
  }
  .chip-button:focus-visible {
    outline: 2px solid var(--ring);
    outline-offset: 2px;
  }
  .dim {
    color: var(--muted-foreground);
    font-weight: var(--weight-regular);
  }
  .danger {
    color: var(--error);
  }
  .remove-row {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--space-3);
  }
</style>
