<script lang="ts">
  import { onMount } from 'svelte';
  import { page } from '$app/state';
  import { invalidateAll } from '$app/navigation';
  import FeedbackState from '#lib/components/FeedbackState.svelte';
  import ImageUpload from '#lib/components/ImageUpload.svelte';
  import LedgerRow from '#lib/components/LedgerRow.svelte';
  import PerforatedDivider from '#lib/components/PerforatedDivider.svelte';
  import ReceiptSurface from '#lib/components/ReceiptSurface.svelte';
  import SaveBar from '#lib/components/SaveBar.svelte';
  import { applySiteDefaultTheme } from '#lib/components/system-theme.ts';
  import { redirectToLogin } from '#lib/api/auth.ts';
  import { SiteError, readSite, removeSiteImage, updateSite, uploadSiteImage } from '#lib/api/site.ts';
  import { VersionError, builtAtLabel, readVersion, type VersionInfo } from '#lib/api/version.ts';
  import { brandInitial, pageTitle, type Site, type SiteTheme } from '#lib/site.ts';

  let site = $state<Site | null>(null), loading = $state(true), loadError = $state('');
  let title = $state(''), subtitle = $state(''), tagline = $state(''), description = $state(''), theme = $state<SiteTheme>('system');
  let slow = $state(false), saving = $state(false), notice = $state(''), error = $state('');
  let imageBusy = $state<'favicon' | 'logo' | null>(null), imageError = $state<Record<string, string>>({});
  let version = $state<VersionInfo | null>(null), versionError = $state(false);
  let disposed = false, token = 0, noticeTimer: ReturnType<typeof setTimeout> | undefined;
  const dirty = $derived(!!site && (title !== site.title || subtitle !== site.subtitle || tagline !== site.footer_tagline || description !== site.description || theme !== site.default_theme));
  $effect(() => { if (dirty) notice = ''; });
  function discard() { if (site) { fill(site); error = ''; } }
  const themes: { value: SiteTheme; label: string }[] = [{ value: 'system', label: '跟随系统' }, { value: 'light', label: '浅色' }, { value: 'dark', label: '深色' }];

  function fill(value: Site) { site = value; title = value.title; subtitle = value.subtitle; tagline = value.footer_tagline; description = value.description; theme = value.default_theme; }
  function expired(cause: unknown) { if ((cause instanceof SiteError || cause instanceof VersionError) && cause.status === 401) { redirectToLogin('expired'); return true; } return false; }
  async function load() {
    const request = ++token; loading = true; loadError = '';
    try { const value = await readSite(); if (disposed || request !== token) return; fill(value); }
    catch (cause) { if (disposed || request !== token || expired(cause)) return; loadError = cause instanceof Error ? cause.message : '站点设置读取失败'; }
    finally { if (!disposed && request === token) loading = false; }
  }
  async function loadVersion() {
    try { const value = await readVersion(); if (!disposed) version = value; }
    catch (cause) { if (disposed || expired(cause)) return; versionError = true; }
  }
  onMount(() => { const wait = setTimeout(() => { slow = true; }, 250); void load(); void loadVersion(); return () => { disposed = true; token++; clearTimeout(noticeTimer); clearTimeout(wait); }; });
  async function save(event: SubmitEvent) {
    event.preventDefault(); if (saving) return; saving = true; notice = ''; error = ''; clearTimeout(noticeTimer);
    try { const value = await updateSite({ title, subtitle, footer_tagline: tagline, description, default_theme: theme }); if (disposed) return; fill(value); applySiteDefaultTheme(value.default_theme); notice = '站点设置已保存。'; await invalidateAll(); }
    catch (cause) { if (disposed || expired(cause)) return; error = cause instanceof Error ? cause.message : '保存失败，请重试'; }
    finally { if (!disposed) { saving = false; if (notice) noticeTimer = setTimeout(() => { notice = ''; }, 6000); } }
  }
  async function change(kind: 'favicon' | 'logo', action: () => Promise<Site>) {
    if (imageBusy) return; imageBusy = kind; imageError = { ...imageError, [kind]: '' };
    try { const value = await action(); if (disposed) return; site = value; await invalidateAll(); }
    catch (cause) { if (disposed || expired(cause)) return; imageError = { ...imageError, [kind]: cause instanceof Error ? cause.message : '图片更新失败，请重试' }; }
    finally { if (!disposed) imageBusy = null; }
  }
</script>
<svelte:head><title>{pageTitle('站点设置', page.data.site)}</title></svelte:head>
<div class="site-settings-page">
  {#if loading}{#if slow}<div><FeedbackState kind="loading" title="正在读取站点设置…" /></div>{/if}
  {:else if loadError}<div><FeedbackState kind="error" title={loadError}><button type="button" class="button-secondary mt-3" onclick={() => void load()}>重新读取</button></FeedbackState></div>
  {:else if site}
  <div class="site-layout">
    <form id="site-form" onsubmit={save} class="site-column" aria-busy={saving}>
      <section class="site-section section-rule" aria-labelledby="site-text-title">
        <h2 id="site-text-title">站点文字</h2>
        <p class="block-hint">显示在侧栏、页脚、浏览器标签和分享图中。</p>
        <div class="block-pair">
          <label class="block-field">站点标题<input class="text-field" required maxlength="40" bind:value={title} disabled={saving} /></label>
          <label class="block-field">侧栏副标题<input class="text-field" maxlength="40" bind:value={subtitle} disabled={saving} /></label>
        </div>
        <label class="block-field">页脚标语<input class="text-field" maxlength="80" bind:value={tagline} disabled={saving} /></label>
        <label class="block-field">站点描述<textarea class="text-field" maxlength="200" rows="3" bind:value={description} disabled={saving}></textarea></label>
      </section>
      <PerforatedDivider variant="plain" class="site-perforation" />
      <fieldset class="site-section" aria-busy={saving}>
        <legend>默认外观</legend>
        <p class="block-hint">访客未在本机手动切换时使用；手动切换始终优先。</p>
        <div class="theme-tiles">
          {#each themes as option}<label class="theme-tile" class:selected={theme === option.value}>
            <input type="radio" name="default-theme" value={option.value} bind:group={theme} disabled={saving} />
            <span class="theme-swatch swatch-{option.value}" aria-hidden="true"><i></i><i></i></span>
            <span class="theme-name">{option.label}</span>
          </label>{/each}
        </div>
      </fieldset>
      <PerforatedDivider variant="plain" class="site-perforation" />
      <section class="site-section" aria-labelledby="version-title" data-testid="version-info">
        <h2 id="version-title">版本信息</h2>
        {#if version}
          <ReceiptSurface variant="well" class="version-well">
            <div class="version-ledger">
              <LedgerRow label="版本" value={`v${version.version}`} testId="app-version" />
              {#if version.build}
                <LedgerRow label="提交" value={version.build.git_sha} testId="app-commit" />
                <LedgerRow label="构建时间" value={builtAtLabel(version.build.built_at)} />
                <LedgerRow label="发布 ID" value={version.build.release_id} />
              {:else}
                <LedgerRow label="来源" value="本地源码运行（非发布包）" />
              {/if}
            </div>
          </ReceiptSurface>
        {:else if versionError}
          <p class="block-hint" role="status">版本信息暂时无法读取。</p>
        {:else}
          <p class="block-hint">正在读取版本信息…</p>
        {/if}
      </section>
    </form>
    <aside class="site-column" aria-label="预览与图标">
      <section class="site-section section-rule" aria-labelledby="site-preview-title">
        <h2 id="site-preview-title">预览</h2>
        <ReceiptSurface variant="well" class="site-preview-well">
          <div class="site-preview">
            <div class="preview-side">
              <span class="preview-mark">{#if site.logo_url}<img src={site.logo_url} alt="" />{:else}{brandInitial(title)}{/if}</span>
              <span class="min-w-0"><span class="preview-title">{title || '站点标题'}</span>{#if subtitle}<span class="preview-sub">{subtitle}</span>{/if}</span>
            </div>
            <p class="preview-foot"><strong>{title || '站点标题'}</strong> {tagline}</p>
          </div>
        </ReceiptSurface>
      </section>
      <PerforatedDivider variant="plain" class="site-perforation" />
      <section class="site-section" aria-labelledby="images-title">
        <h2 id="images-title">图标</h2>
        <p class="block-hint">支持 PNG、JPEG、WebP，不超过 5 MiB；自动居中裁成正方形并移除元数据。</p>
        <ImageUpload label="站内标志" src={site.logo_url} fallback={brandInitial(site.title)} busy={imageBusy === 'logo'} error={imageError.logo} hint="显示在侧栏、顶栏和分享图。" onselect={file => void change('logo', () => uploadSiteImage('logo', file))} onremove={() => void change('logo', () => removeSiteImage('logo'))} />
        <ImageUpload label="浏览器图标" src={site.favicon_url} fallback={brandInitial(site.title)} busy={imageBusy === 'favicon'} error={imageError.favicon} hint="显示在浏览器标签页。" onselect={file => void change('favicon', () => uploadSiteImage('favicon', file))} onremove={() => void change('favicon', () => removeSiteImage('favicon'))} />
      </section>
    </aside>
  </div>
  <SaveBar form="site-form" {dirty} busy={saving} message={notice} {error} label="保存站点设置" busyLabel="正在保存站点设置…" ondiscard={discard} />
  {/if}
</div>

<style>
  .site-settings-page {
    min-width: 0;
  }
  .site-settings-page > :global(.site-layout) {
    margin-top: 0;
  }
  .site-settings-page > :global(.save-bar-slot) {
    margin-top: var(--space-6);
  }
  .site-column {
    display: grid;
    gap: var(--space-6);
    align-content: start;
    min-width: 0;
  }
  .site-column :global(.site-perforation) {
    margin-block: 0;
  }
  .site-section {
    display: grid;
    align-content: start;
    gap: var(--space-3);
    min-width: 0;
  }
  .site-section h2,
  .site-section > legend {
    font-size: var(--text-card);
    font-weight: var(--weight-semibold);
    line-height: var(--line-height-heading);
    padding: 0;
  }
  .site-section > legend {
    float: left;
    width: 100%;
    margin-bottom: var(--space-2);
  }
  .site-settings-page :global(.theme-tile) {
    border-color: var(--control-border);
  }
  .site-settings-page :global(.theme-tile.selected) {
    border-color: var(--primary);
  }
  .site-settings-page :global(.site-preview-well) {
    padding: var(--space-4);
  }
  .site-settings-page :global(.site-preview) {
    padding: 0;
    border: 0;
    border-radius: 0;
    background: transparent;
  }
  .version-ledger {
    display: grid;
    gap: var(--space-1);
    min-width: 0;
  }
  .version-ledger :global(.ledger-value) {
    font-family: var(--font-mono);
    font-size: var(--text-small);
    font-weight: var(--weight-medium);
    white-space: normal;
    overflow-wrap: anywhere;
  }
</style>
