import { describe, expect, it, vi } from 'vitest';
import {
  AssistantError,
  parseAgentDocument,
  parseAgentDocumentRevision,
  parseAgentDocumentRevisions,
  parseSseEvent,
  readAgentDocumentRevision,
  restoreAgentDocumentRevision,
} from '../../src/lib/api/ai-assistant.ts';

const saved = {
  kind: 'memory',
  content: '# 记忆\n',
  revision: 3,
  max_chars: 3000,
  is_default: false,
  updated_by: 'assistant',
  updated_at: '2026-12-16T12:00:00Z',
};

describe('agent documents', () => {
  it('accepts saved and default documents and rebuilds them from known fields', () => {
    expect(parseAgentDocument({ ...saved, extra: 'x' }, 'memory')).toEqual(saved);
    const fresh = { ...saved, revision: 0, is_default: true, updated_by: null, updated_at: null };
    expect(parseAgentDocument(fresh, 'memory').is_default).toBe(true);
  });

  it('rejects a document of the wrong kind or with inconsistent revision state', () => {
    for (const bad of [
      { ...saved, kind: 'soul' },
      { ...saved, revision: 0 },
      { ...saved, is_default: true },
      { ...saved, updated_by: 'admin' },
      { ...saved, updated_by: null },
      { ...saved, updated_at: null },
      { ...saved, max_chars: 0 },
      { ...saved, content: 1 },
    ]) {
      expect(() => parseAgentDocument(bad, 'memory')).toThrow(AssistantError);
    }
  });

  it('rejects invalid revision numbers before requesting the server', async () => {
    const unusedFetch = vi.fn();
    await expect(readAgentDocumentRevision('memory', 0, unusedFetch as typeof fetch)).rejects.toMatchObject({
      code: 'VALIDATION_ERROR',
    });
    await expect(readAgentDocumentRevision('memory', Number.NaN, unusedFetch as typeof fetch)).rejects.toMatchObject({
      code: 'VALIDATION_ERROR',
    });
    await expect(restoreAgentDocumentRevision('memory', 0, 1, unusedFetch as typeof fetch)).rejects.toMatchObject({
      code: 'VALIDATION_ERROR',
    });
    await expect(restoreAgentDocumentRevision('memory', 1, -1, unusedFetch as typeof fetch)).rejects.toMatchObject({
      code: 'VALIDATION_ERROR',
    });
    expect(unusedFetch).not.toHaveBeenCalled();
  });

  it('parses revision lists and single revisions', () => {
    const list = parseAgentDocumentRevisions({
      items: [{ revision: 2, updated_by: 'user', chars: 12, created_at: '2026-12-16T12:00:00Z' }],
      total: 1,
      limit: 50,
      offset: 0,
    });
    expect(list.items[0]).toEqual({ revision: 2, updated_by: 'user', chars: 12, created_at: '2026-12-16T12:00:00Z' });
    expect(() => parseAgentDocumentRevisions({ items: [{ revision: 0 }], total: 1, limit: 50, offset: 0 })).toThrow();
    const one = parseAgentDocumentRevision(
      { kind: 'soul', revision: 1, content: '# 教练\n', updated_by: 'user', created_at: '2026-12-16T12:00:00Z' },
      'soul',
    );
    expect(one.content).toBe('# 教练\n');
  });

  it('reads memory_updated stream events and ignores malformed ones', () => {
    expect(parseSseEvent('memory_updated', '{"revision":4}')).toEqual({
      event: 'memory_updated',
      data: { revision: 4 },
    });
    expect(parseSseEvent('memory_updated', '{"revision":0}')).toBeNull();
    expect(parseSseEvent('memory_updated', '{"revision":"4"}')).toBeNull();
  });
});
