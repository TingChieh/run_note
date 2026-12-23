import { describe, expect, it } from 'vitest';
import { canSeeAssistant, canSeeWellbeing, isRecordingRoute, recordHref } from '#lib/navigation.ts';

describe('phone shell', () => {
  it('keeps 开跑 on the signed-in account, whatever view is open', () => {
    expect(recordHref({ is_admin: true })).toBe('/activities/record');
    expect(recordHref({ is_admin: false })).toBe('/workspace/activities/record');
  });

  it('treats only the live recorder as immersive', () => {
    for (const path of ['/activities/record', '/activities/record/', '/workspace/activities/record'])
      expect(isRecordingRoute(path), path).toBe(true);
    for (const path of ['/activities', '/activities/recorder', '/p/ui_runner/activities/record', '/'])
      expect(isRecordingRoute(path), path).toBe(false);
  });

  it('offers the assistant and wellbeing only to their owner', () => {
    expect(canSeeAssistant(null, true)).toBe(false);
    expect(canSeeAssistant({}, false)).toBe(false);
    expect(canSeeAssistant({}, true)).toBe(true);
    const runner = { wellbeing_allowed: true, wellbeing_enabled: true };
    expect(canSeeWellbeing(runner, true)).toBe(true);
    expect(canSeeWellbeing(runner, false)).toBe(false);
    expect(canSeeWellbeing({ ...runner, wellbeing_enabled: false }, true)).toBe(false);
    expect(canSeeWellbeing({ ...runner, wellbeing_allowed: false }, true)).toBe(false);
  });
});
