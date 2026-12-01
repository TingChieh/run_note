import { defineConfig } from '@playwright/test';
import base from './playwright.ui.config.ts';
export default defineConfig({
  ...base,
  testMatch: ['admin-users.spec.ts', 'admin-receipt.spec.ts', 'admin-readonly-activities.spec.ts', 'admin-unified-design.spec.ts'],
});
