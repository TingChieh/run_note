import { defineConfig } from '@playwright/test';
import base from './playwright.ui.config.ts';

// Duration-balanced extended UI suite running in parallel with the 6 frontend-ui shards.
export default defineConfig({
  ...base,
  testMatch: [
    'activity-replay.spec.ts',
    'wellbeing.spec.ts',
  ],
});
