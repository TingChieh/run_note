<script lang="ts">
  import { page } from '$app/state';
  import WorkoutForm from '#lib/components/strength/WorkoutForm.svelte';
</script>

{#key page.params.id}<WorkoutForm id={page.params.id ?? ''} />{/key}
