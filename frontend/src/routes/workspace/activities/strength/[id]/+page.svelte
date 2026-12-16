<script lang="ts">
  import { page } from '$app/state';
  import WorkoutDetail from '#lib/components/strength/WorkoutDetail.svelte';
</script>

{#key page.params.id}<WorkoutDetail id={page.params.id ?? ''} />{/key}
