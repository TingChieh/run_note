import { describe, expect, it } from 'vitest';
import { scrubbed } from '#lib/components/strength/scrub.ts';

const weight = { step: 2.5, min: 0, max: 1000 };
const reps = { step: 1, min: 1, max: 1000 };

describe('scrubbed', () => {
  it('moves the typed value by whole steps without float noise', () => {
    expect(scrubbed('42.5', '', 1, weight)).toBe('45');
    expect(scrubbed('0.1', '', 3, { step: 0.1, min: 0, max: 10 })).toBe('0.4');
    expect(scrubbed('12', '', -2, reps)).toBe('10');
  });

  it('starts an empty or unreadable field from the set above, else from zero', () => {
    expect(scrubbed('', '50', 1, weight)).toBe('52.5');
    expect(scrubbed(' ', '', 1, weight)).toBe('2.5');
    expect(scrubbed('abc', '8', -1, reps)).toBe('7');
    expect(scrubbed('20,5', '', 0, weight)).toBe('20.5');
  });

  it('stays inside the range the server accepts', () => {
    expect(scrubbed('1', '', -5, reps)).toBe('1');
    expect(scrubbed('', '', -1, weight)).toBe('0');
    expect(scrubbed('999', '', 10, weight)).toBe('1000');
  });
});
