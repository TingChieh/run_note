<script lang="ts">
  import { onMount, tick } from 'svelte';
  import { watchSystemTheme } from '#lib/components/system-theme.ts';
  import { isCapacitorNative } from '#lib/capacitor-env.ts';
  import { page } from '$app/state';
  import { contextAPI, viewContext, viewsOwnRecords } from '#lib/api/view-context.ts';
  import { ActivityError } from '#lib/api/activities.ts';
  import { redirectToLogin } from '#lib/api/auth.ts';
  import { loadActivityPoster, type ActivityPosterData } from '#lib/share/activity-poster-data.ts';
  import { activityPosterHasRoute, activityPosterStyles, renderActivityPoster, type ActivityPosterStyle } from '#lib/share/activity-poster-render.ts';
  import { loadPosterLogo, posterPalette } from '#lib/share/route-poster-render.ts';

  // `showTrigger={false}` when another control (the share menu) opens it through `open()`.
  let { activityId, label = '生成分享图', showTrigger = true }: { activityId: string; label?: string; showTrigger?: boolean } = $props();

  // Only a signed-in viewer looking at their own record may create a share image:
  // their workspace, the root showcase as site owner, or their own named showcase.
  const allowed = $derived(viewsOwnRecords(page.url.pathname, page.data.user));
  // Always read through the authenticated own-data API so the backend enforces session and owner scope.
  const own = viewContext('/workspace');
  const ownFetch: typeof fetch = (input, init) => fetch(typeof input === 'string' ? contextAPI(own, input) : input, init);
  let dialog = $state<HTMLDialogElement>(null!), trigger = $state<HTMLButtonElement>(null!), themeProbe = $state<HTMLElement>(null!);
  let mounted = $state(false), visible = $state(false), loading = $state(false), sharing = $state(false), canShare = $state(false), nativeApp = $state(false);
  let image = $state(''), error = $state(''), style = $state<ActivityPosterStyle>('trace'), theme = $state<'auto' | 'light' | 'dark'>('auto');
  let data = $state.raw<ActivityPosterData | null>(null), dataFor = '', dataVersion = $state(0);
  const themes = [{ id: 'auto', name: '跟随网站' }, { id: 'light', name: '日间' }, { id: 'dark', name: '夜间' }] as const;
  const routed = $derived(activityPosterHasRoute(style));
  let controller: AbortController | null = null;
  let blob = $state.raw<Blob | null>(null), disposed = false, loadToken = 0, renderToken = 0;
  let rendering = $state(false), renderFailed = $state(false), renderedFor = $state(''), appearance = $state(0);
  // What the preview must show for the current choices; export waits until the finished PNG matches it,
  // so a redraw (e.g. switching to a route-free style) can never hand out the previous image.
  const selectionKey = (activeStyle: ActivityPosterStyle, activeTheme: typeof theme, version: number, source: number) =>
    `${activeStyle}|${activeTheme === 'auto' ? `auto:${version}` : activeTheme}|${source}`;
  const currentSelection = $derived(selectionKey(style, theme, appearance, dataVersion));
  const exportReady = $derived(!rendering && !sharing && !!image && !!blob && renderedFor === currentSelection);
  let logo: ImageBitmap | null = null, logoFor: string | null | undefined, logoLoad: Promise<void> = Promise.resolve(), logoToken = 0;
  function ensureLogo() {
    const url = page.data.site?.logo_url ?? null;
    if (url === logoFor) return logoLoad;
    logoFor = url;
    const token = ++logoToken;
    return logoLoad = loadPosterLogo(url).then(bitmap => {
      if (disposed || token !== logoToken) { bitmap?.close(); return; }
      logo?.close(); logo = bitmap;
    });
  }
  const filename = () => `runnote-${activityId.slice(0, 8)}.png`;
  function release() { if (image) URL.revokeObjectURL(image); image = ''; blob = null; canShare = false; renderedFor = ''; }
  function stop() { controller?.abort(); controller = null; ++loadToken; ++renderToken; loading = false; rendering = false; renderFailed = false; error = ''; release(); data = null; dataFor = ''; }
  // Leaving one's own view (logout, another subject) or switching record drops cached data and images.
  $effect(() => { if (!allowed || (dataFor && dataFor !== activityId)) { stop(); visible = false; if (dialog?.open) dialog.close(); } });
  let returnFocus: HTMLElement | null = null;
  /** Opens the dialog; focus goes back to `from` (default: this component's own button) on close. */
  export function open(from: HTMLElement | null = null) { if (!allowed || !mounted) return; returnFocus = from ?? trigger; stop(); visible = true; dialog.showModal(); void load(); }
  function close() { stop(); visible = false; dialog.close(); }
  async function load() {
    const request = ++loadToken, id = activityId;
    const cancelled = () => disposed || !visible || request !== loadToken;
    controller = new AbortController();
    const signal = controller.signal;
    loading = true; error = '';
    try {
      const result = await loadActivityPoster({ id, withRoute: true, cancelled,
        fetcher: (input, init) => ownFetch(input, { ...init, signal: init?.signal ? AbortSignal.any([signal, init.signal]) : signal }) });
      if (cancelled()) return;
      data = result; dataFor = id; ++dataVersion; loading = false; controller = null;
      void render();
    } catch (cause) {
      if (cancelled()) return;
      loading = false; controller = null;
      if (cause instanceof ActivityError && cause.status === 401) {
        close(); redirectToLogin('expired'); return;
      }
      error = cause instanceof Error ? cause.message : '读取跑步记录失败，请重试';
    }
  }
  /** Local redraw only: never fetches. */
  async function render() {
    if (!visible || !data) return;
    const request = ++renderToken, source = data, sourceVersion = dataVersion;
    rendering = true;
    if (renderFailed) error = '';
    renderFailed = false;
    let output: Blob, target: string, version: number;
    try {
      do {
        version = appearance;
        await ensureLogo(); await tick();
        if (disposed || !visible || request !== renderToken) return;
        const activeTheme = theme, activeStyle = style;
        target = selectionKey(activeStyle, activeTheme, version, sourceVersion);
        output = await renderActivityPoster(source, posterPalette(activeTheme === 'auto' ? dialog : themeProbe), activeStyle, { title: page.data.site?.title || 'RunNote', logo });
        if (disposed || !visible || request !== renderToken) return;
      } while (theme === 'auto' && version !== appearance);
    } catch {
      // Never fall back to the previous image: its style (and route) no longer matches the choice.
      if (!disposed && visible && request === renderToken) { release(); rendering = false; renderFailed = true; error = '图片绘制失败，请重试'; }
      return;
    }
    release();
    blob = output; image = URL.createObjectURL(output); renderedFor = target; rendering = false;
    try {
      canShare = typeof navigator.share === 'function' && typeof navigator.canShare === 'function' &&
        navigator.canShare({ files: [new File([output], filename(), { type: 'image/png' })] });
    } catch { canShare = false; }
  }
  function download() {
    if (!exportReady || !image || !blob) return;
    const link = document.createElement('a'); link.href = image; link.download = filename();
    document.body.append(link); link.click(); link.remove();
  }
  async function share() {
    if (!exportReady || !blob || !canShare) return;
    const request = renderToken, file = new File([blob], filename(), { type: 'image/png' });
    sharing = true; error = '';
    try { await navigator.share({ files: [file] }); }
    catch (cause) {
      if (!disposed && request === renderToken && !(cause instanceof DOMException && cause.name === 'AbortError')) error = '系统分享未完成，可以保存 PNG 后分享';
    } finally { if (!disposed) sharing = false; }
  }
  onMount(() => {
    mounted = true;
    nativeApp = isCapacitorNative();
    const unwatch = watchSystemTheme(() => { ++appearance; if (visible && theme === 'auto') void render(); });
    return () => { disposed = true; unwatch(); stop(); ++logoToken; logo?.close(); logo = null; };
  });
</script>

{#if allowed}
<!-- Hidden token probe, present only for a fixed appearance: resolves it without switching the site theme
     and keeps the page's single `.sport-theme` shell unique otherwise. -->
{#if visible && theme !== 'auto'}<div hidden data-poster-theme={theme}><div class="sport-theme" bind:this={themeProbe}></div></div>{/if}
{#if showTrigger}<button bind:this={trigger} type="button" class="button-secondary" disabled={!mounted} onclick={() => open()}>{label}</button>{/if}
<dialog bind:this={dialog} class="poster-dialog" data-glass-overlay aria-labelledby="activity-poster-title" aria-describedby="activity-poster-description"
  oncancel={(event) => { event.preventDefault(); close(); }}
  onclose={() => { if (dialog.open) return; stop(); visible = false; returnFocus?.focus(); }}>
  <div class="poster-heading"><h2 id="activity-poster-title">生成分享图</h2><button type="button" class="button-secondary" onclick={close}>关闭</button></div>
  <p id="activity-poster-description" class="poster-help">把这次跑步，变成一张可以珍藏的图片。</p>
  <div class="poster-workspace">
    <div class="poster-options">
      <fieldset class="poster-group" disabled={sharing}>
        <legend>图片外观</legend>
        <div class="poster-appearance-options">
          {#each themes as option}
            <label class:selected={theme === option.id}><input type="radio" name="activity-poster-theme" value={option.id} bind:group={theme} onchange={() => void render()} />{option.name}</label>
          {/each}
        </div>
      </fieldset>
      <fieldset class="poster-group" disabled={sharing}>
        <legend>图片样式</legend>
        <div class="poster-style-grid">
          {#each activityPosterStyles as preset}
            <label class="poster-style" class:selected={style === preset.id}>
              <input type="radio" name="activity-poster-style" aria-label={preset.name} aria-describedby={`activity-poster-style-${preset.id}`} value={preset.id} bind:group={style} onchange={() => void render()} />
              <svg viewBox="0 0 96 132" aria-hidden="true" focusable="false">
                <rect class="mini-background" width="96" height="132" rx="6" />
                {#if preset.id === 'trace'}
                  <rect class="mini-primary" x="8" y="10" width="9" height="9" rx="2" /><rect class="mini-muted" x="21" y="13" width="24" height="3" rx="1" />
                  <rect class="mini-ink" x="8" y="26" width="34" height="5" rx="1" />
                  <path class="mini-route" d="M14 74 L30 52 L44 62 L60 38 L82 46" /><circle class="mini-start" cx="14" cy="74" r="3" /><circle class="mini-end" cx="82" cy="46" r="3" />
                  <path class="mini-divider" d="M8 92H88" /><rect class="mini-ink" x="8" y="98" width="48" height="14" rx="1" />
                  <rect class="mini-muted" x="8" y="120" width="22" height="3" rx="1" /><rect class="mini-muted" x="52" y="120" width="26" height="3" rx="1" />
                {:else if preset.id === 'sport'}
                  <rect class="mini-primary" x="0" y="0" width="96" height="86" rx="8" />
                  <rect class="mini-primary-ink" x="8" y="10" width="26" height="4" rx="1" />
                  <path class="mini-route-light" d="M18 52 L32 34 L46 42 L60 22 L80 30" />
                  <rect class="mini-primary-ink" x="8" y="62" width="52" height="16" rx="1" />
                  <rect class="mini-ink" x="8" y="96" width="40" height="5" rx="1" />
                  <rect class="mini-muted" x="8" y="112" width="22" height="3" rx="1" /><rect class="mini-muted" x="52" y="112" width="26" height="3" rx="1" />
                {:else if preset.id === 'ticket'}
                  <rect class="mini-card" x="10" y="8" width="76" height="116" rx="5" />
                  <path class="mini-heading" d="M10 13a5 5 0 0 1 5-5h66a5 5 0 0 1 5 5v18H10Z" />
                  <rect class="mini-heading-ink" x="16" y="16" width="30" height="6" rx="1" />
                  <path class="mini-route" d="M24 62 L36 46 L48 54 L60 38 L74 44" /><circle class="mini-start" cx="24" cy="62" r="2.5" /><circle class="mini-end" cx="74" cy="44" r="2.5" />
                  <path class="mini-dash" d="M16 76H80" />
                  <rect class="mini-ink" x="16" y="84" width="44" height="12" rx="1" />
                  <rect class="mini-muted" x="16" y="104" width="16" height="3" rx="1" /><rect class="mini-ink" x="58" y="103" width="22" height="4" rx="1" />
                  <rect class="mini-muted" x="16" y="112" width="16" height="3" rx="1" /><rect class="mini-ink" x="58" y="111" width="22" height="4" rx="1" />
                {:else}
                  <rect class="mini-primary" x="8" y="10" width="9" height="9" rx="2" /><rect class="mini-muted" x="21" y="13" width="24" height="3" rx="1" />
                  <rect class="mini-primary" x="8" y="30" width="34" height="46" rx="2" />
                  <rect class="mini-ink" x="8" y="82" width="42" height="12" rx="1" />
                  {#each [0, 1, 2] as index}
                    <path class="mini-divider" d={`M8 ${100 + index * 11}H88`} />
                    <rect class="mini-muted" x="8" y={103 + index * 11} width="14" height="3" rx="1" /><rect class="mini-ink" x="58" y={103 + index * 11} width="30" height="4" rx="1" />
                  {/each}
                {/if}
              </svg>
              <span class="poster-style-name">{preset.name}</span>
              <span id={`activity-poster-style-${preset.id}`} class="poster-help">{preset.description}</span>
            </label>
          {/each}
        </div>
      </fieldset>
      <p class="poster-help">1080 × 1920 高清 PNG</p>
      {#if loading}<p role="status" aria-live="polite">正在读取这次跑步…</p>{:else if rendering}<p role="status" aria-live="polite">正在绘制图片…</p>{/if}
      {#if error}<p role="alert">{error}</p>{#if !data && !loading}<button type="button" class="button-secondary" onclick={() => void load()}>重新读取</button>
        {:else if renderFailed && !rendering && !loading}<button type="button" class="button-secondary" onclick={() => void render()}>重新绘制</button>{/if}{/if}
      <p class="poster-privacy">{routed ? '图片包含路线形状和起终点，请确认后分享。' : '图片只包含统计数字，不含路线形状。'}图片在本机生成，不会自动发送。</p>
      <div class="poster-save">
        {#if !nativeApp}<button type="button" class="button-secondary" disabled={!exportReady} onclick={download}>保存 PNG</button>{/if}
        {#if canShare}<button type="button" class="button-secondary" disabled={!exportReady} onclick={() => void share()}>{sharing ? '正在分享…' : '分享图片'}</button>{/if}
      </div>
      {#if nativeApp && !canShare}<p class="poster-help" role="status">当前客户端暂不支持直接保存图片文件，请在浏览器中打开保存 PNG。</p>{/if}
    </div>
    <div class="poster-preview" aria-busy={loading || rendering} data-rendering={rendering ? 'true' : 'false'}>
      {#if image}<img src={image} alt="单次跑步分享图预览" width="1080" height="1920" />
      {:else}<div class="poster-placeholder"><p>{loading ? '正在读取…' : renderFailed ? '图片绘制失败，请重试。' : '正在绘制预览…'}</p></div>{/if}
    </div>
  </div>
</dialog>
{/if}

<style>
  dialog{margin:auto;padding:var(--space-6);border:1px solid var(--border);border-radius:var(--radius-card);background:var(--surface);color:var(--foreground);}
  dialog{opacity:0;transform:translateY(1rem) scale(.97);transition:opacity 220ms ease,transform 320ms cubic-bezier(.22,.61,.36,1),overlay 320ms allow-discrete,display 320ms allow-discrete;}
  dialog[open]{opacity:1;transform:none;}
  dialog::backdrop{background:var(--surface-backdrop);opacity:0;transition:opacity 260ms ease,overlay 320ms allow-discrete,display 320ms allow-discrete;}
  dialog[open]::backdrop{opacity:1;}
  @starting-style{dialog[open]{opacity:0;transform:translateY(1rem) scale(.97);}dialog[open]::backdrop{opacity:0;}}
  @media(prefers-reduced-motion:reduce){dialog,dialog::backdrop,.poster-preview[data-rendering='true'] img{transition:none;}}
  .poster-heading{display:flex;align-items:center;justify-content:space-between;gap:var(--space-4);}.poster-heading h2{font-size: var(--text-section);font-weight: var(--weight-semibold);}
  .poster-workspace{grid-template-columns:minmax(0,1.4fr) minmax(0,1fr);}
  .poster-options{display:grid;gap:var(--space-4);min-width:0;}
  .poster-help,.poster-privacy{font-size:var(--text-small);color:var(--muted-foreground);overflow-wrap:anywhere;}.poster-privacy{padding-top:var(--space-2);border-top:1px solid var(--border);}
  .poster-group{min-width:0;margin:0;padding:0;border:0;}.poster-group legend{margin-bottom:var(--space-2);}
  .poster-appearance-options{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:var(--space-2);}
  .poster-appearance-options label{display:flex;align-items:center;justify-content:center;gap:var(--space-2);min-height:2.75rem;padding:var(--space-2) var(--space-3);border:1px solid var(--control-border);border-radius:var(--radius-control);font-size:var(--text-small);cursor:pointer;}.poster-appearance-options label.selected{border-color:var(--primary);background:var(--primary-soft);}.poster-appearance-options label:has(input:focus-visible){outline:2px solid var(--ring);outline-offset:2px;}.poster-group:disabled label{opacity:.65;cursor:wait;}.poster-appearance-options input{margin:0;}
  .poster-style-grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:var(--space-2);}
  .poster-style{position:relative;display:grid;gap:var(--space-1);min-width:0;padding:var(--space-3);border:1px solid var(--control-border);border-radius:var(--radius-control);background:var(--surface);cursor:pointer;}.poster-style.selected{border-color:var(--primary);background:var(--primary-soft);}.poster-style:has(input:focus-visible){outline:2px solid var(--ring);outline-offset:2px;}
  .poster-style input{position:absolute;right:var(--space-2);top:var(--space-2);width:1rem;height:1rem;margin:0;}.poster-style svg{width:100%;}.poster-style-name{font-size:var(--text-small);font-weight: var(--weight-semibold);}
  .mini-background{fill:var(--background);}.mini-heading{fill:var(--sport-yellow);}.mini-heading-ink{fill:var(--sport-heading-ink);}.mini-primary{fill:var(--primary);}.mini-primary-ink{fill:var(--primary-foreground);}.mini-ink{fill:var(--foreground);}.mini-muted{fill:var(--muted-foreground);}.mini-divider{stroke:var(--border);}.mini-card{fill:var(--surface);stroke:var(--border);}.mini-dash{fill:none;stroke:var(--border);stroke-dasharray:3 2;}.mini-route,.mini-route-light{fill:none;stroke-width:2.5;stroke-linecap:round;stroke-linejoin:round;}.mini-route{stroke:var(--primary);}.mini-route-light{stroke:var(--sport-yellow);}.mini-start{fill:var(--success);}.mini-end{fill:var(--foreground);}
  .poster-save{display:flex;flex-wrap:wrap;gap:var(--space-3);padding-bottom:calc(var(--space-2) + var(--safe-bottom));}.poster-preview{min-width:0;border-radius:var(--radius-sheet);background:var(--desk);border:1px solid var(--border);}
  .poster-preview :global(img){border-radius:var(--radius-sheet);}.poster-preview[data-rendering='true'] :global(img){opacity:.65;transition:opacity 120ms ease;}
  .poster-placeholder{min-height:24rem;display:flex;align-items:center;justify-content:center;padding:var(--space-6);border:1px dashed var(--border);border-radius:var(--radius-sheet);color:var(--muted-foreground);}
  @media(max-width:719px),(max-height:500px){dialog{padding:var(--space-4);}.poster-appearance-options label{gap:var(--space-1);padding-inline:var(--space-2);white-space:nowrap;}.poster-workspace{grid-template-columns:minmax(0,1fr);}.poster-placeholder{min-height:12rem;}.poster-save>button{flex:1;}}
</style>
