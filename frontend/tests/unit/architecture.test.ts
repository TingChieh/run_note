import { readdirSync, readFileSync } from 'node:fs';
import { join, relative } from 'node:path';
import { describe, expect, it } from 'vitest';

// Executable form of the frontend rules in AGENTS.md section 5. Each failure names the file and
// the rule; fix the code rather than adding an exception here.

const ROOT = join(import.meta.dirname, '../..');
const SKIP = new Set(['src/lib/api/generated', 'src/lib/data', 'src/lib/vendor']);

function files(path: string): string[] {
  if (SKIP.has(relative(ROOT, path))) return [];
  if (/\.(ts|js|svelte)$/.test(path)) return [path];
  try {
    return readdirSync(path, { withFileTypes: true }).flatMap((entry) => files(join(path, entry.name)));
  } catch {
    return [];
  }
}

const sources = files(join(ROOT, 'src')).map((path) => ({
  path: relative(ROOT, path),
  text: readFileSync(path, 'utf8'),
}));

function violations(pattern: RegExp, allowed: (path: string) => boolean = () => false): string[] {
  return sources.flatMap(({ path, text }) =>
    allowed(path)
      ? []
      : text.split('\n').flatMap((line, index) => (pattern.test(line) ? [`${path}:${index + 1}: ${line.trim()}`] : [])),
  );
}

const isServer = (path: string) =>
  path.startsWith('src/lib/server/') || /(\+page\.server|\+layout\.server|\+server|hooks\.server)\.ts$/.test(path);

describe('frontend architecture rules', () => {
  it('scans the source tree', () => {
    expect(sources.length).toBeGreaterThan(100);
  });

  it('uses runes and $app/state, not stores or event dispatchers', () => {
    expect(violations(/['"]\$app\/stores['"]|['"]svelte\/store['"]|createEventDispatcher/)).toEqual([]);
  });

  it('imports internal modules through #lib, not $lib', () => {
    expect(violations(/from ['"]\$lib\//)).toEqual([]);
  });

  it('loads maplibre-gl, echarts and three only on demand (SSR safety)', () => {
    // Static value imports are allowed only in *-runtime.ts modules, which are themselves only
    // reached through import(); `import type` is always fine.
    const heavy = /^\s*import\s+(?!type\b)[^(]*from\s+['"](maplibre-gl|echarts|three)(\/[^'"]*)?['"]/;
    expect(violations(heavy, (path) => path.endsWith('-runtime.ts'))).toEqual([]);
    expect(violations(/^\s*import\s+(?!type\b)[^(]*from\s+['"][^'"]*-runtime(\.ts)?['"]/)).toEqual([]);
  });

  it('never calls map.setStyle (theme changes go through paint properties)', () => {
    expect(violations(/\bmap\??\.setStyle\(/)).toEqual([]);
  });

  it('links markers to an issue and explains every suppression', () => {
    // AGENTS.md "注释": TODO/FIXME/HACK/XXX name a tracked issue, e.g. TODO(#12); a disabled check
    // says why. The project has no ESLint, and @ts-ignore hides errors that @ts-expect-error reports.
    expect(violations(/(\/\/|\/\*|<!--).*\b(TODO|FIXME|HACK|XXX)\b(?!\(#\d+\))/)).toEqual([]);
    expect(violations(/svelte-ignore [\w-]+(\s+[\w-]+)*\s*-->/)).toEqual([]);
    expect(violations(/@ts-ignore|eslint-disable|@ts-expect-error\s*$/)).toEqual([]);
  });

  it('keeps src/lib/server out of client code', () => {
    expect(violations(/from ['"](#lib|\.\.?)\/[^'"]*\bserver\/[^'"]*['"]/, isServer)).toEqual([]);
  });

  it('routes expired-session redirects through redirectToLogin', () => {
    expect(
      violations(/location\.(replace|assign)\([^)]*\/admin\?reason=expired/, (path) => path === 'src/lib/api/auth.ts'),
    ).toEqual([]);
  });

  it('names sections in Chinese: English display lines belong to share images and the annual story', () => {
    expect(
      violations(/>[^<{]*\b[A-Z]{4,} [A-Z]{3,}\b[^<]*</, (path) => /StoryShareDialog|records\/story\//.test(path)),
    ).toEqual([]);
  });

  it('draws one kind of line inside a section: a hairline (dashes mean empty slots or a perforation)', () => {
    const shared = /PunchChart|PerforatedDivider/;
    expect(
      violations(
        /border-(top|bottom|left|right): *(1px (dashed|dotted)|2px solid) var\(--(rule|border|leader-line|perforation-line)\)/,
        (path) => shared.test(path),
      ),
    ).toEqual([]);
  });

  it('uses only spacing tokens that exist (an unknown one silently computes to 0)', () => {
    const css = readFileSync(join(ROOT, 'src/app.css'), 'utf8');
    const defined = new Set([...css.matchAll(/^\s*(--space-\d+):/gm)].map((match) => match[1]));
    expect(defined.size).toBeGreaterThan(5);
    const unknown = sources.flatMap(({ path, text }) =>
      [...text.matchAll(/var\((--space-\d+)\)/g)]
        .filter((match) => !defined.has(match[1]))
        .map((match) => `${path}: ${match[1]}`),
    );
    expect(unknown).toEqual([]);
  });

  it('uses only corner radii from the scale in app.css', () => {
    const css = readFileSync(join(ROOT, 'src/app.css'), 'utf8');
    const glass = readFileSync(join(ROOT, 'src/lib/styles/liquid-glass-controls.css'), 'utf8');
    const defined = new Set([...(css + glass).matchAll(/(--radius-[a-z-]+):/g)].map((match) => match[1]));
    const unknown = sources.flatMap(({ path, text }) =>
      [...text.matchAll(/var\((--radius-[a-z-]+)/g)]
        .filter((match) => !defined.has(match[1]))
        .map((match) => `${path}: ${match[1]}`),
    );
    expect(unknown).toEqual([]);
    // A page or component that redefines a step brings back two shapes for one kind of element.
    expect(violations(/--radius-(mark|tag|control|well|receipt-sheet|card|pill):/)).toEqual([]);
  });

  it('gives every dialog the overlay material and every irreversible delete the danger button', () => {
    // The recording confirmations and the shared-run sheet are printed as paper receipts, without glass (brand.md §6.9).
    const paper = /RecordingWorkspace|TogetherRecordSheet/;
    const plain = sources
      .filter(({ path }) => !paper.test(path))
      .flatMap(({ path, text }) =>
        [...text.matchAll(/<dialog\b(?:=>|[^>])*>/g)]
          .filter((match) => !match[0].includes('data-glass-overlay'))
          .map((match) => `${path}: ${match[0].split('\n').slice(0, 2).join(' ')}`),
      );
    expect(plain).toEqual([]);
    const primaryDeletes = sources.flatMap(({ path, text }) =>
      [...text.matchAll(/<button\b((?:=>|[^>])*)>[^<]*确认删除/g)]
        .filter((match) => /button-primary|bg-primary/.test(match[1]))
        .map((match) => `${path}: ${match[0].slice(-60)}`),
    );
    expect(primaryDeletes).toEqual([]);
  });
});
