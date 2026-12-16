import { describe, expect, it } from 'vitest';
import { pageDescription, pageNoindex, robotsTxt, sitemapXml } from '../../src/lib/seo';

describe('public metadata', () => {
  it('gives each public page its own description and keeps private pages out of the index', () => {
    expect(pageDescription('/', 200, 'fallback')).toContain('日历');
    expect(pageDescription('/activities', 200, 'fallback')).not.toBe(pageDescription('/', 200, 'fallback'));
    expect(pageDescription('/privacy', 200, 'fallback')).toContain('删除');
    expect(pageDescription('/nope', 404, 'fallback')).toContain('不存在');
    expect(pageNoindex('/admin', 200)).toBe(true);
    expect(pageNoindex('/workspace/activities', 200)).toBe(true);
    expect(pageNoindex('/activities', 404)).toBe(true);
    expect(pageNoindex('/activities', 200)).toBe(false);
    expect(pageNoindex('/privacy', 200)).toBe(false);
    expect(pageNoindex('/activities/strength', 200)).toBe(true);
    expect(pageNoindex('/ai/memory', 200)).toBe(true);
    expect(pageDescription('/activities/strength', 200, 'fallback')).not.toContain('查看这次跑步');
  });
  it('publishes a robots file and a static sitemap', () => {
    const robots = robotsTxt('https://run.example');
    for (const path of [
      '/admin',
      '/workspace',
      '/settings',
      '/api',
      '/shared',
      '/public',
      '/activities/strength',
      '/ai/memory',
    ]) {
      expect(robots).toContain(`Disallow: ${path}\n`);
    }
    expect(robots).not.toContain('Disallow: /\n');
    expect(robots).toContain('Sitemap: https://run.example/sitemap.xml');
    const sitemap = sitemapXml('https://run.example');
    expect(sitemap).toContain('https://run.example/');
    expect(sitemap).toContain('https://run.example/activities');
    expect(sitemap).toContain('https://run.example/privacy');
    expect(sitemap).not.toContain('/activities/wall');
    for (const path of ['/admin', '/settings', '/shared', '/public', '/api']) expect(sitemap).not.toContain(path);
  });
});
