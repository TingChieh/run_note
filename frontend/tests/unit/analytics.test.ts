import { describe, expect, it } from 'vitest';
import { analyticsScriptUrl, analyticsWebsiteId, pageView } from '#lib/analytics.ts';

const ORIGIN = 'https://run.example.com';

describe('visitor statistics', () => {
  it('reports the route template, so tokens, usernames, IDs and titles never leave the page', () => {
    expect(pageView('/shared/[token]', '', ORIGIN)).toEqual({ url: '/shared/[token]', referrer: '', title: '' });
    expect(pageView('/p/[username]/activities/[id]', '', ORIGIN)?.url).toBe('/p/[username]/activities/[id]');
  });

  it('skips addresses that match no route', () => {
    expect(pageView(null, '', ORIGIN)).toBeNull();
  });

  it('keeps only the origin of an external referrer', () => {
    expect(pageView('/', 'https://search.example.org/q?word=secret', ORIGIN)?.referrer).toBe(
      'https://search.example.org',
    );
    expect(pageView('/', `${ORIGIN}/shared/abc`, ORIGIN)?.referrer).toBe('');
    expect(pageView('/', 'about:blank', ORIGIN)?.referrer).toBe('');
  });

  it('is off without settings and refuses malformed ones', () => {
    expect(analyticsScriptUrl(undefined)).toBeNull();
    expect(analyticsWebsiteId('')).toBeNull();
    expect(analyticsScriptUrl('https://stats.example.com/script.js')).toBe('https://stats.example.com/script.js');
    expect(() => analyticsScriptUrl('http://stats.example.com/script.js')).toThrow();
    expect(() => analyticsScriptUrl('javascript:alert(1)')).toThrow();
    expect(() => analyticsWebsiteId('not-a-uuid')).toThrow();
  });
});
