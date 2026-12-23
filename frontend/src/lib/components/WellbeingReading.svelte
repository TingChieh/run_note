<script lang="ts">
  // The value of a bar, printed on the widget's title row. Tapping it opens a box to type the value: Enter or leaving the box applies it, Escape drops it.
  let {
    text,
    unit = '',
    start,
    label,
    inputLabel,
    inputmode = 'numeric',
    placeholder = '',
    disabled = false,
    apply,
  }: {
    text: string | null;
    unit?: string;
    /** What the box opens with. */
    start: string;
    label: string;
    inputLabel: string;
    inputmode?: 'numeric' | 'text';
    placeholder?: string;
    disabled?: boolean;
    /** Takes what was typed; false keeps the box open and marks it wrong. */
    apply: (typed: string) => boolean;
  } = $props();
  let editing = $state(false),
    draft = $state(''),
    invalid = $state(false),
    box = $state<HTMLInputElement>(),
    button = $state<HTMLButtonElement>();
  let opened = '',
    refocus = false;
  function open() {
    draft = opened = start;
    invalid = false;
    editing = true;
  }
  function finish(keep: boolean, byKey = false) {
    if (!editing) return;
    const typed = draft.trim();
    // Only what was typed counts: leaving the box untouched must not put the old value back over one set meanwhile.
    if (keep && typed !== '' && typed !== opened && !apply(typed)) {
      invalid = true;
      return;
    }
    refocus = byKey;
    editing = false;
  }
  $effect(() => {
    if (!editing || !box) return;
    box.focus();
    box.select();
  });
  $effect(() => {
    if (editing || !button || !refocus) return;
    refocus = false;
    button.focus();
  });
</script>

{#if editing}
  <input
    bind:this={box}
    bind:value={draft}
    class="quick"
    {inputmode}
    {placeholder}
    aria-label={inputLabel}
    aria-invalid={invalid}
    onblur={() => finish(true)}
    onkeydown={(event) => {
      if (event.key !== 'Enter' && event.key !== 'Escape') return;
      event.preventDefault();
      finish(event.key === 'Enter', true);
    }}
  />
{:else}
  <button bind:this={button} type="button" class="reading" {disabled} aria-label={label} onclick={open}
    >{#if text === null}<span class="none">—</span>{:else}<strong>{text}</strong>{#if unit}<small>{unit}</small
        >{/if}{/if}</button
  >
{/if}

<style>
  .reading {
    display: inline-flex;
    flex: none;
    align-items: center;
    justify-content: flex-end;
    gap: 0.125rem;
    min-width: 2.75rem;
    min-height: 2.75rem;
    padding: 0;
    line-height: var(--line-height-solid);
    font-variant-numeric: tabular-nums;
    cursor: text;
  }
  .reading:focus-visible,
  .quick:focus-visible {
    outline: 2px solid var(--ring);
    outline-offset: 1px;
  }
  .reading strong {
    color: var(--tone);
    font-size: var(--text-section);
    font-weight: var(--weight-bold);
  }
  .reading small {
    color: var(--muted-foreground);
    font-size: var(--text-small);
  }
  .none {
    color: var(--muted-foreground);
    font-size: var(--text-section);
  }
  .quick {
    flex: none;
    width: 4.5rem;
    min-height: 2.75rem;
    padding: 0 0.25rem;
    border: 1.5px solid var(--tone);
    border-radius: var(--radius-control);
    background: var(--surface);
    color: var(--foreground);
    font-size: var(--text-body);
    font-weight: var(--weight-bold);
    text-align: center;
    font-variant-numeric: tabular-nums;
  }
  .quick[aria-invalid='true'] {
    border-color: var(--error);
  }
</style>
