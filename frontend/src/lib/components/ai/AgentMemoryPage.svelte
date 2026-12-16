<script lang="ts">
  import { onMount } from 'svelte';
  import { page } from '$app/state';
  import PageHeader from '#lib/components/PageHeader.svelte';
  import PerforatedDivider from '#lib/components/PerforatedDivider.svelte';
  import ReceiptSurface from '#lib/components/ReceiptSurface.svelte';
  import FeedbackState from '#lib/components/FeedbackState.svelte';
  import PageSkeleton from '#lib/components/PageSkeleton.svelte';
  import { pageTitle } from '#lib/site.ts';
  import { useViewContext } from '#lib/view-context.ts';
  import { redirectToLogin } from '#lib/api/auth.ts';
  import {
    AssistantError,
    listAgentDocumentRevisions,
    readAgentDocument,
    readAgentDocumentRevision,
    restoreAgentDocumentRevision,
    saveAgentDocument,
    type AgentDocument,
    type AgentDocumentRevision,
    type AgentDocumentRevisionItem,
    type DocumentKind,
  } from '#lib/api/ai-assistant.ts';

  const view = useViewContext();
  const KINDS: { kind: DocumentKind; title: string; file: string }[] = [
    { kind: 'memory', title: '长期记忆', file: 'memory.md' },
    { kind: 'soul', title: '助手设定', file: 'soul.md' },
  ];

  interface Editor {
    doc: AgentDocument | null;
    draft: string;
    busy: boolean;
    error: string;
    conflict: boolean;
    saved: string;
    revisions: AgentDocumentRevisionItem[] | null;
    revisionsError: string;
    preview: AgentDocumentRevision | null;
    previewError: string;
  }

  const blank = (): Editor => ({
    doc: null,
    draft: '',
    busy: false,
    error: '',
    conflict: false,
    saved: '',
    revisions: null,
    revisionsError: '',
    preview: null,
    previewError: '',
  });
  let editors = $state<Record<DocumentKind, Editor>>({ memory: blank(), soul: blank() });
  let loading = $state(true);
  let loadError = $state('');
  let disposed = false;
  let token = 0;
  const previewTokens: Record<DocumentKind, number> = { memory: 0, soul: 0 };
  const revisionsTokens: Record<DocumentKind, number> = { memory: 0, soul: 0 };

  const charCount = (value: string) => [...value.replace(/\r\n?/g, '\n')].length;

  function expired(cause: unknown): boolean {
    if (cause instanceof AssistantError && cause.status === 401) {
      editors = { memory: blank(), soul: blank() };
      redirectToLogin('expired');
      return true;
    }
    return false;
  }

  const message = (cause: unknown, fallback: string) => (cause instanceof AssistantError ? cause.message : fallback);
  const timeLabel = (value: string | null) =>
    value ? new Date(value).toLocaleString('zh-CN', { hour12: false }) : '—';
  const authorLabel = (value: string | null) => (value === 'assistant' ? '助手' : '你');

  async function loadAll() {
    const request = ++token;
    loading = true;
    loadError = '';
    try {
      const [memory, soul] = await Promise.all([readAgentDocument('memory'), readAgentDocument('soul')]);
      if (disposed || request !== token) return;
      editors = {
        memory: { ...blank(), doc: memory, draft: memory.content },
        soul: { ...blank(), doc: soul, draft: soul.content },
      };
    } catch (cause) {
      if (disposed || request !== token || expired(cause)) return;
      loadError = message(cause, '暂时读不到记忆，请稍后重试');
    } finally {
      if (!disposed && request === token) loading = false;
    }
  }

  onMount(() => {
    void loadAll();
    return () => {
      disposed = true;
    };
  });

  function accept(kind: DocumentKind, doc: AgentDocument, note: string) {
    editors[kind] = { ...editors[kind], doc, draft: doc.content, busy: false, error: '', conflict: false, saved: note };
    if (editors[kind].revisions) void loadRevisions(kind);
  }

  function fail(kind: DocumentKind, cause: unknown, fallback: string) {
    if (disposed || expired(cause)) return;
    const conflict = cause instanceof AssistantError && cause.code === 'DOCUMENT_CONFLICT';
    editors[kind] = { ...editors[kind], busy: false, error: message(cause, fallback), conflict, saved: '' };
  }

  async function save(kind: DocumentKind, event: SubmitEvent) {
    event.preventDefault();
    const editor = editors[kind];
    if (!editor.doc || editor.busy) return;
    editors[kind] = { ...editor, busy: true, error: '', saved: '' };
    try {
      const doc = await saveAgentDocument(kind, editor.draft, editor.doc.revision);
      if (!disposed) accept(kind, doc, `已保存为第 ${doc.revision} 版`);
    } catch (cause) {
      fail(kind, cause, '保存失败，请稍后重试');
    }
  }

  async function reload(kind: DocumentKind) {
    if (editors[kind].busy) return;
    editors[kind] = { ...editors[kind], busy: true, error: '', saved: '' };
    try {
      const doc = await readAgentDocument(kind);
      if (!disposed) accept(kind, doc, '已载入最新内容');
    } catch (cause) {
      fail(kind, cause, '暂时读不到最新内容');
    }
  }

  async function loadRevisions(kind: DocumentKind) {
    const req = ++revisionsTokens[kind];
    editors[kind] = { ...editors[kind], revisionsError: '' };
    try {
      const list = await listAgentDocumentRevisions(kind);
      if (!disposed && req === revisionsTokens[kind]) {
        editors[kind] = { ...editors[kind], revisions: list.items, revisionsError: '' };
      }
    } catch (cause) {
      if (disposed || req !== revisionsTokens[kind] || expired(cause)) return;
      editors[kind] = { ...editors[kind], revisionsError: message(cause, '暂时读不到修订历史') };
    }
  }

  async function preview(kind: DocumentKind, revision: number) {
    const req = ++previewTokens[kind];
    editors[kind] = { ...editors[kind], previewError: '' };
    try {
      const item = await readAgentDocumentRevision(kind, revision);
      if (!disposed && req === previewTokens[kind]) {
        editors[kind] = { ...editors[kind], preview: item, previewError: '' };
      }
    } catch (cause) {
      if (disposed || req !== previewTokens[kind] || expired(cause)) return;
      editors[kind] = { ...editors[kind], previewError: message(cause, '暂时读不到这一版') };
    }
  }

  async function restore(kind: DocumentKind, revision: number) {
    const editor = editors[kind];
    if (!editor.doc || editor.busy) return;
    editors[kind] = { ...editor, busy: true, error: '', saved: '' };
    try {
      const doc = await restoreAgentDocumentRevision(kind, revision, editor.doc.revision);
      if (!disposed) accept(kind, { ...doc }, `已恢复第 ${revision} 版，保存为第 ${doc.revision} 版`);
      if (!disposed) editors[kind] = { ...editors[kind], preview: null, previewError: '' };
    } catch (cause) {
      fail(kind, cause, '恢复失败，请稍后重试');
    }
  }

  function exportFile(kind: DocumentKind, file: string) {
    const blob = new Blob([editors[kind].draft], { type: 'text/markdown;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = file;
    link.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }

  async function importFile(kind: DocumentKind, event: Event) {
    const input = event.currentTarget as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (!file || editors[kind].busy) return;
    const max = editors[kind].doc?.max_chars ?? 0;
    const maxBytes = Math.max(max * 6, 65536);
    if (file.size > maxBytes) {
      editors[kind] = { ...editors[kind], error: `文件超过 ${max} 字，未导入`, conflict: false, saved: '' };
      return;
    }
    let text: string;
    try {
      text = await file.text();
    } catch {
      if (!disposed) {
        editors[kind] = { ...editors[kind], error: '读取文件失败，请重试', conflict: false, saved: '' };
      }
      return;
    }
    if (disposed || editors[kind].busy) return;
    if (text.includes('\0')) {
      editors[kind] = { ...editors[kind], error: '仅支持导入纯文本 Markdown 文件', conflict: false, saved: '' };
      return;
    }
    const normalized = text.replace(/\r\n?/g, '\n');
    if (charCount(normalized) > max) {
      editors[kind] = { ...editors[kind], error: `文件超过 ${max} 字，未导入`, conflict: false, saved: '' };
      return;
    }
    editors[kind] = {
      ...editors[kind],
      draft: normalized,
      error: '',
      conflict: false,
      saved: '已导入到编辑框，保存后生效',
    };
  }
</script>

<svelte:head>
  <title>{pageTitle('记忆', page.data.site)}</title>
</svelte:head>

{#snippet colophon()}
  <div class="receipt-colophon" data-testid="memory-colophon">
    <PerforatedDivider variant="plain" class="colophon-rule" />
    <p class="memory-note" role="note">两份文档在你同意后作为系统提示发送给 AI 供应商，不出现在任何公开或分享页面。</p>
  </div>
{/snippet}

<!-- Same shell as the AI 助手 page (receipt-ai): desk -> receipt sheet with the PageHeader as ticket cap -> documents -> colophon. -->
<div class="editorial-page memory-page receipt-ai">
  <ReceiptSurface variant="sheet" serrated punched testId="memory-receipt" footer={colophon}>
    {#snippet header()}
      <PageHeader title="记忆">
        {#snippet actions()}
          <a class="button-secondary" href={view.href('/ai')}>返回 AI 助手</a>
        {/snippet}
      </PageHeader>
    {/snippet}
    <div class="memory-body">
      {#if loading}
        <PageSkeleton title="正在读取记忆…" />
      {:else if loadError}
        <FeedbackState kind="error" title="暂时读不到记忆"
          ><p>{loadError}</p>
          <button type="button" class="button-secondary" onclick={loadAll}>重试</button></FeedbackState
        >
      {:else}
        {#each KINDS as { kind, title, file } (kind)}
          {@const editor = editors[kind]}
          {@const doc = editor.doc}
          {#if doc}
            {@const length = charCount(editor.draft)}
            {@const changed = editor.draft !== doc.content}
            <section
              class="settings-editorial-group wide-body memory-section"
              aria-labelledby="doc-{kind}"
              data-testid="memory-doc-{kind}"
            >
              <div class="settings-editorial-lead">
                <h2 id="doc-{kind}">{title}</h2>
                <p class="doc-file">{file}</p>
                <p class="doc-meta">
                  {#if doc.is_default}默认内容，尚未保存{:else}第 {doc.revision} 版 · {authorLabel(doc.updated_by)} · {timeLabel(
                      doc.updated_at,
                    )}{/if}
                </p>
              </div>
              <div class="settings-editorial-body">
                <form class="doc-form" onsubmit={(event) => save(kind, event)}>
                  <label class="sr-only" for="doc-input-{kind}">{title}（{file}）</label>
                  <textarea
                    id="doc-input-{kind}"
                    class="text-field doc-input"
                    bind:value={editor.draft}
                    rows={kind === 'memory' ? 18 : 10}
                    spellcheck="false"
                    aria-invalid={length > doc.max_chars}
                    aria-describedby="doc-count-{kind}"
                    disabled={editor.busy}></textarea>
                  <div class="doc-actions">
                    <span id="doc-count-{kind}" class="doc-count" class:over={length > doc.max_chars}
                      >{length.toLocaleString('zh-CN')} / {doc.max_chars.toLocaleString('zh-CN')} 字</span
                    >
                    <button
                      type="submit"
                      class="button-primary"
                      disabled={editor.busy || !changed || length > doc.max_chars}
                      data-testid="memory-save-{kind}">{editor.busy ? '正在保存…' : '保存'}</button
                    >
                    {#if changed}
                      <button
                        type="button"
                        class="button-secondary"
                        disabled={editor.busy}
                        onclick={() => (editors[kind] = { ...editor, draft: doc.content, error: '', saved: '' })}
                        >放弃修改</button
                      >
                    {/if}
                    <button type="button" class="button-secondary" onclick={() => exportFile(kind, file)}>导出</button>
                    <label class="button-secondary import-button"
                      >导入<input
                        class="sr-only"
                        type="file"
                        accept=".md,.markdown,.txt,text/markdown,text/plain"
                        disabled={editor.busy}
                        onchange={(event) => importFile(kind, event)}
                      /></label
                    >
                  </div>
                  {#if editor.error}
                    <p role="alert" class="form-error">
                      {editor.error}
                      {#if editor.conflict}
                        <button type="button" class="inline-link" disabled={editor.busy} onclick={() => reload(kind)}
                          >载入最新内容</button
                        >
                      {/if}
                    </p>
                  {:else if editor.saved}
                    <p role="status" class="doc-saved">{editor.saved}</p>
                  {/if}
                </form>

                <details
                  class="doc-history"
                  ontoggle={(event) => {
                    if ((event.currentTarget as HTMLDetailsElement).open && !editor.revisions) void loadRevisions(kind);
                  }}
                >
                  <summary>修订历史</summary>
                  {#if editor.revisionsError}
                    <p role="alert" class="form-error">
                      {editor.revisionsError}
                      <button type="button" class="inline-link" onclick={() => loadRevisions(kind)}>重试</button>
                    </p>
                  {:else if !editor.revisions}
                    <p class="history-empty">正在读取…</p>
                  {:else if editor.revisions.length === 0}
                    <p class="history-empty">还没有保存过。</p>
                  {:else}
                    <ol class="history-list" data-testid="memory-history-{kind}">
                      {#each editor.revisions as item (item.revision)}
                        <li class="history-row">
                          <span class="history-label"
                            >第 {item.revision} 版 · {authorLabel(item.updated_by)} · {timeLabel(item.created_at)} · {item.chars}
                            字</span
                          >
                          <span class="history-actions">
                            <button type="button" class="inline-link" onclick={() => preview(kind, item.revision)}
                              >查看</button
                            >
                            {#if item.revision !== doc.revision}
                              <button
                                type="button"
                                class="inline-link"
                                disabled={editor.busy}
                                onclick={() => restore(kind, item.revision)}>恢复</button
                              >
                            {/if}
                          </span>
                        </li>
                      {/each}
                    </ol>
                    {#if editor.previewError}
                      <p role="alert" class="form-error">{editor.previewError}</p>
                    {/if}
                    {#if editor.preview}
                      <figure class="history-preview">
                        <figcaption>第 {editor.preview.revision} 版</figcaption>
                        <!-- svelte-ignore a11y_no_noninteractive_tabindex (scrollable code preview needs keyboard scroll) -->
                        <pre tabindex="0">{editor.preview.content}</pre>
                      </figure>
                    {/if}
                  {/if}
                </details>
              </div>
            </section>
          {/if}
        {/each}
      {/if}
    </div>
  </ReceiptSurface>
</div>

<style>
  .memory-page {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    min-width: 0;
  }
  .memory-body {
    display: grid;
    min-width: 0;
  }
  .receipt-colophon {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: var(--space-3);
    min-width: 0;
  }
  .receipt-colophon :global(.colophon-rule) {
    margin-block: 0;
  }
  .memory-note {
    margin: 0;
    color: var(--muted-foreground);
    font-size: var(--text-caption);
    line-height: var(--line-height-body);
  }
  /* The first document sits right under the ticket cap, so it drops the group hairline. */
  .memory-section:first-child {
    border-top: 0;
    padding-top: 0;
  }
  .doc-file,
  .doc-meta,
  .doc-count {
    color: var(--muted-foreground);
    font-family: var(--font-mono);
    font-size: var(--text-small);
    font-weight: var(--weight-regular);
    font-variant-numeric: tabular-nums;
  }
  .doc-meta {
    margin: 0;
  }
  .doc-form {
    display: grid;
    gap: var(--space-3);
    min-width: 0;
  }
  .doc-input {
    width: 100%;
    font-family: var(--font-mono);
    font-size: var(--text-small);
    line-height: var(--line-height-body);
    resize: vertical;
  }
  .doc-actions {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--space-2) var(--space-3);
  }
  .doc-count {
    margin-inline-end: auto;
  }
  .doc-count.over {
    color: var(--error);
  }
  .import-button {
    cursor: pointer;
  }
  .import-button:focus-within {
    outline: 2px solid var(--ring);
    outline-offset: 2px;
  }
  .form-error,
  .doc-saved {
    margin: 0;
    font-size: var(--text-small);
  }
  .form-error {
    color: var(--error);
  }
  .doc-saved {
    color: var(--muted-foreground);
  }
  .inline-link {
    padding: 0;
    border: 0;
    background: none;
    color: var(--primary);
    font: inherit;
    text-decoration: underline;
    cursor: pointer;
  }
  .inline-link:disabled {
    color: var(--muted-foreground);
    cursor: default;
  }
  .doc-history summary {
    color: var(--muted-foreground);
    font-size: var(--text-small);
    cursor: pointer;
  }
  .history-empty {
    margin: var(--space-2) 0 0;
    color: var(--muted-foreground);
    font-size: var(--text-small);
  }
  .history-list {
    display: grid;
    margin: var(--space-2) 0 0;
    padding: 0;
    list-style: none;
  }
  .history-row {
    display: flex;
    flex-wrap: wrap;
    justify-content: space-between;
    gap: var(--space-1) var(--space-3);
    padding-block: var(--space-2);
    border-bottom: 1px dotted var(--border);
    font-size: var(--text-small);
  }
  .history-label {
    color: var(--muted-foreground);
    font-family: var(--font-mono);
    font-variant-numeric: tabular-nums;
  }
  .history-actions {
    display: flex;
    gap: var(--space-3);
  }
  .history-preview {
    margin: var(--space-3) 0 0;
  }
  .history-preview figcaption {
    color: var(--muted-foreground);
    font-size: var(--text-small);
  }
  .history-preview pre {
    max-height: 20rem;
    margin: var(--space-2) 0 0;
    padding: var(--space-3);
    overflow: auto;
    border: 1px solid var(--border);
    border-radius: var(--radius-field);
    font-family: var(--font-mono);
    font-size: var(--text-small);
    white-space: pre-wrap;
    overflow-wrap: anywhere;
  }
</style>
