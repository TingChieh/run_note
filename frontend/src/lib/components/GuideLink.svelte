<script lang="ts">
  import { useViewContext } from '#lib/view-context.ts';
  import type { GuideSection } from '#lib/guide.ts';
  /** `label` stays 数据说明 at the end of a page; give a specific one only next to the control it explains. */
  let { section, label = '数据说明' }: { section: GuideSection; label?: string } = $props();
  const view = useViewContext();
</script>

<a class="guide-link" href={view.href(`/guide#${section}`)} data-testid={`guide-link-${section}`}
  >{label}<svg
    viewBox="0 0 24 24"
    width="16"
    height="16"
    fill="none"
    stroke="currentColor"
    stroke-width="1.8"
    stroke-linecap="round"
    stroke-linejoin="round"
    aria-hidden="true"><path d="m9 6 6 6-6 6" /></svg
  ></a
>
