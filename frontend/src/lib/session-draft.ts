const PREFIX = 'runnote:session-draft:';
const MAX_AGE_MS = 2 * 60 * 60 * 1000;

interface StoredDraft<T> {
  v: 1;
  userId: string;
  savedAt: number;
  data: T;
}

function getSessionStorage(): Storage | null {
  try {
    return typeof window !== 'undefined' ? window.sessionStorage : null;
  } catch {
    return null;
  }
}

export function saveSessionDraft<T>(key: string, userId: string | null | undefined, data: T): boolean {
  if (!key || !userId) return false;
  const store = getSessionStorage();
  if (!store) return false;
  try {
    const payload: StoredDraft<T> = { v: 1, userId, savedAt: Date.now(), data };
    store.setItem(`${PREFIX}${key}`, JSON.stringify(payload));
    return true;
  } catch {
    return false;
  }
}

export function readSessionDraft<T>(
  key: string,
  userId: string | null | undefined,
  validate: (value: unknown) => T | null,
): T | null {
  if (!key) return null;
  const store = getSessionStorage();
  if (!store) return null;
  const fullKey = `${PREFIX}${key}`;
  let raw: string | null = null;
  try {
    raw = store.getItem(fullKey);
  } catch {
    return null;
  }
  if (!raw) return null;
  try {
    const parsed = JSON.parse(raw) as Partial<StoredDraft<unknown>>;
    const validMeta =
      !!parsed &&
      typeof parsed === 'object' &&
      parsed.v === 1 &&
      typeof parsed.userId === 'string' &&
      parsed.userId.length > 0 &&
      typeof parsed.savedAt === 'number' &&
      Number.isFinite(parsed.savedAt);
    if (!validMeta || Date.now() - parsed.savedAt! > MAX_AGE_MS) {
      store.removeItem(fullKey);
      return null;
    }
    // Cross-account isolation: discard immediately when the signed-in user does not match.
    if (!userId || parsed.userId !== userId) {
      store.removeItem(fullKey);
      return null;
    }
    const validated = validate(parsed.data);
    if (validated === null) {
      store.removeItem(fullKey);
      return null;
    }
    return validated;
  } catch {
    try {
      store.removeItem(fullKey);
    } catch {
      // Ignore storage cleanup errors.
    }
    return null;
  }
}

export function hasSessionDraft(key: string, userId: string | null | undefined): boolean {
  return readSessionDraft(key, userId, (value) => (value !== undefined ? value : null)) !== null;
}

export function clearSessionDraft(key: string): void {
  const store = getSessionStorage();
  if (!store || !key) return;
  try {
    store.removeItem(`${PREFIX}${key}`);
  } catch {
    // Ignore storage cleanup errors.
  }
}

export function purgeForeignSessionDrafts(userId: string | null | undefined): void {
  const store = getSessionStorage();
  if (!store) return;
  try {
    const keys: string[] = [];
    for (let index = 0; index < store.length; index++) {
      const key = store.key(index);
      if (key && key.startsWith(PREFIX)) keys.push(key);
    }
    for (const fullKey of keys) {
      if (!userId) {
        store.removeItem(fullKey);
        continue;
      }
      const raw = store.getItem(fullKey);
      if (!raw) continue;
      try {
        const parsed = JSON.parse(raw) as { v?: unknown; userId?: unknown; savedAt?: unknown };
        if (
          parsed?.v !== 1 ||
          typeof parsed.userId !== 'string' ||
          parsed.userId !== userId ||
          typeof parsed.savedAt !== 'number' ||
          !Number.isFinite(parsed.savedAt) ||
          Date.now() - parsed.savedAt > MAX_AGE_MS
        ) {
          store.removeItem(fullKey);
        }
      } catch {
        store.removeItem(fullKey);
      }
    }
  } catch {
    // Ignore storage cleanup errors.
  }
}

export function clearAllSessionDrafts(): void {
  purgeForeignSessionDrafts(null);
}

/** Writes a form's unsaved edits as a session draft; returns true when it wrote one. */
type DraftKeeper = () => boolean;
const keepers = new Set<DraftKeeper>();

/**
 * Lets a mounted form keep its unsaved edits when the session ends outside its own requests
 * (the layout's focus/visibility identity check or a background 401). Returns the unregister function.
 */
export function registerSessionDraftKeeper(keep: DraftKeeper): () => void {
  keepers.add(keep);
  return () => {
    keepers.delete(keep);
  };
}

/** Asks every mounted form to keep its unsaved edits; true when at least one draft was written. */
export function keepSessionDrafts(): boolean {
  let kept = false;
  for (const keep of keepers) {
    try {
      kept = keep() || kept;
    } catch {
      // One broken form must not stop the others from keeping their drafts.
    }
  }
  return kept;
}
