import { defineConfig } from '@playwright/test';
import base from './playwright.ui.config.ts';

// Duration-balanced extended UI suite running in parallel with the 4 frontend-ui shards.
export default defineConfig({
  ...base,
  testMatch: [
    'activity-replay.spec.ts',
    'basemaps.spec.ts',
    'route-groups.spec.ts',
    'wellbeing.spec.ts',
  ],
});
