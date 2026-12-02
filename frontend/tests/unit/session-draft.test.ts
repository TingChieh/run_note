import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  clearAllSessionDrafts,
  clearSessionDraft,
  hasSessionDraft,
  keepSessionDrafts,
  purgeForeignSessionDrafts,
  readSessionDraft,
  registerSessionDraftKeeper,
  saveSessionDraft,
} from '../../src/lib/session-draft';

class MemoryStorage implements Storage {
  #map = new Map<string, string>();
  get length(): number {
    return this.#map.size;
  }
  clear(): void {
    this.#map.clear();
  }
  getItem(key: string): string | null {
    return this.#map.get(key) ?? null;
  }
  key(index: number): string | null {
    return [...this.#map.keys()][index] ?? null;
  }
  removeItem(key: string): void {
    this.#map.delete(key);
  }
  setItem(key: string, value: string): void {
    this.#map.set(key, value);
  }
}

describe('sessionStorage draft preservation', () => {
  let store: MemoryStorage;

  beforeEach(() => {
    store = new MemoryStorage();
    vi.stubGlobal('window', { sessionStorage: store });
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    vi.useRealTimers();
  });

  const validateText = (value: unknown): { note: string } | null =>
    value && typeof value === 'object' && typeof (value as { note?: unknown }).note === 'string'
      ? { note: (value as { note: string }).note }
      : null;

  it('saves, restores, and clears drafts for the matching user', () => {
    expect(saveSessionDraft('wellbeing-day:2026-12-01', 'user-a', { note: '睡得不错' })).toBe(true);
    expect(hasSessionDraft('wellbeing-day:2026-12-01', 'user-a')).toBe(true);
    expect(readSessionDraft('wellbeing-day:2026-12-01', 'user-a', validateText)).toEqual({ note: '睡得不错' });

    clearSessionDraft('wellbeing-day:2026-12-01');
    expect(hasSessionDraft('wellbeing-day:2026-12-01', 'user-a')).toBe(false);
    expect(readSessionDraft('wellbeing-day:2026-12-01', 'user-a', validateText)).toBeNull();
  });

  it('discards drafts across accounts and deletes the foreign entry', () => {
    saveSessionDraft('activity-edit:123', 'user-a', { note: '仅本人草稿' });
    expect(readSessionDraft('activity-edit:123', 'user-b', validateText)).toBeNull();
    // Foreign read must remove the stored entry so even switching back will not resurrect stale data.
    expect(store.length).toBe(0);
    expect(readSessionDraft('activity-edit:123', 'user-a', validateText)).toBeNull();
  });

  it('purges foreign drafts on account switch while preserving matching user drafts and unrelated keys', () => {
    store.setItem('unrelated-key', 'keep-me');
    saveSessionDraft('form-a', 'user-a', { note: 'A' });
    saveSessionDraft('form-b', 'user-b', { note: 'B' });

    purgeForeignSessionDrafts('user-b');
    expect(store.getItem('unrelated-key')).toBe('keep-me');
    expect(readSessionDraft('form-a', 'user-a', validateText)).toBeNull();
    expect(readSessionDraft('form-b', 'user-b', validateText)).toEqual({ note: 'B' });

    clearAllSessionDrafts();
    expect(store.getItem('unrelated-key')).toBe('keep-me');
    expect(readSessionDraft('form-b', 'user-b', validateText)).toBeNull();
  });

  it('expires stale drafts and rejects corrupted or invalid payloads', () => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date('2026-12-02T00:00:00Z'));
    saveSessionDraft('goals', 'user-a', { note: '30' });

    vi.advanceTimersByTime(2 * 60 * 60 * 1000 + 1000);
    expect(readSessionDraft('goals', 'user-a', validateText)).toBeNull();
    expect(store.length).toBe(0);

    store.setItem('runnote:session-draft:corrupt', '{bad-json');
    expect(readSessionDraft('corrupt', 'user-a', validateText)).toBeNull();
    expect(store.length).toBe(0);

    saveSessionDraft('wrong-shape', 'user-a', { note: 12345 });
    expect(readSessionDraft('wrong-shape', 'user-a', validateText)).toBeNull();
    expect(store.length).toBe(0);
  });

  it('refuses to save without a user id', () => {
    expect(saveSessionDraft('goals', null, { note: '30' })).toBe(false);
    expect(saveSessionDraft('goals', '', { note: '30' })).toBe(false);
    expect(store.length).toBe(0);
  });

  it('asks every mounted form to keep its draft when the session ends elsewhere', () => {
    let dirty = true;
    const unregisterNote = registerSessionDraftKeeper(
      () => dirty && saveSessionDraft('note', 'user-a', { note: '晨跑' }),
    );
    const unregisterClean = registerSessionDraftKeeper(() => false);
    const unregisterBroken = registerSessionDraftKeeper(() => {
      throw new Error('broken form');
    });
    expect(keepSessionDrafts()).toBe(true);
    expect(readSessionDraft('note', 'user-a', validateText)).toEqual({ note: '晨跑' });

    clearSessionDraft('note');
    dirty = false;
    expect(keepSessionDrafts()).toBe(false);
    expect(store.length).toBe(0);

    dirty = true;
    unregisterNote();
    unregisterClean();
    unregisterBroken();
    expect(keepSessionDrafts()).toBe(false);
    expect(store.length).toBe(0);
  });
});
