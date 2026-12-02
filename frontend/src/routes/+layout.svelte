<script lang="ts">
  import { setContext } from 'svelte';
  import { VIEW_CONTEXT } from '#lib/view-context.ts';
  import { viewContext } from '#lib/api/view-context.ts';
  import '../app.css';
  import type { Component, Snippet } from 'svelte';
  import { onMount } from 'svelte';
  import { beforeNavigate } from '$app/navigation';
  import { navigating, page } from '$app/state';
  import AppNavigation from '#lib/components/AppNavigation.svelte';
  import MobileTabBar from '#lib/components/MobileTabBar.svelte';
  import ExploreTabs from '#lib/components/ExploreTabs.svelte';
  import MobileAccountLinks from '#lib/components/MobileAccountLinks.svelte';
  import { exploreSectionFor, isRecordingRoute } from '#lib/navigation.ts';
  import PageHeader from '#lib/components/PageHeader.svelte';
  import PerforatedDivider from '#lib/components/PerforatedDivider.svelte';
  import ReceiptSurface from '#lib/components/ReceiptSurface.svelte';
  import SettingsTabs from '#lib/components/SettingsTabs.svelte';
  import { provideSettingsHeader } from '#lib/settings-header.svelte.ts';
  import FeedbackState from '#lib/components/FeedbackState.svelte';
  import PageSkeleton from '#lib/components/PageSkeleton.svelte';
  import { AuthError, authWrite, isProtected, readSession, redirectToLogin } from '#lib/api/auth.ts';
  import { liquidGlass } from '#lib/styles/liquid-glass.ts';
  import { installDialogScrollLock } from '#lib/styles/dialog-scroll-lock.ts';
  import ThemeToggle from '#lib/components/ThemeToggle.svelte';
  import { PROJECT_URL, SITE_DEFAULTS, brandInitial } from '#lib/site.ts';
  import { pageDescription, pageNoindex } from '#lib/seo.ts';
  import { initializeTheme } from '#lib/components/system-theme.ts';
  import { installCapacitorBackHandler } from '#lib/capacitor-back.ts';
  import { isCapacitorNative } from '#lib/capacitor-env.ts';
  import { installCapacitorThemeSync } from '#lib/capacitor-theme.ts';
  import { clearHealthGrantHistory } from '#lib/capacitor-health.ts';
  import { clearAllSessionDrafts, keepSessionDrafts, purgeForeignSessionDrafts } from '#lib/session-draft.ts';
  import { clearNativeAccountSessions, nativeIdentityCleanupScope } from '#lib/capacitor-recorder.ts';
  import {
    RECORDING_CLAIM_CONTEXT,
    RecordingPersistenceError,
    claimRecordingAccountAtomic,
    clearAccountRecordingData,
    clearPrivateRecordingData,
    clearStaleAccountGenerationAtomic,
    getActiveRecordingAccountSnapshot,
    reconcileVerifiedRecordingAccount,
    type ClaimAccountResult,
    type RecordingClaimContext,
    type StaleGenerationGuard,
  } from '#lib/recording-store.ts';
  import {
    abortAllRecordingUploads,
    flushRecordingUploadQueue,
    isAccountChangeAuthBroadcast,
    rearmScheduledRecordingUpload,
  } from '#lib/recording-uploader.ts';
  import { buildCacheNamespace, clearPrivateOfflineCache, ensureAccountCacheIsolation } from '#lib/offline-cache.ts';
  import { syncCompanionActivities } from '#lib/companion-sync.ts';

  let { children }: { children: Snippet } = $props();
  let checking = $state(false),
    busy = $state(false),
    mounted = $state(false),
    offline = $state(false),
    message = $state('');
  let identityBlocked = $state(false);
  let publicMenuOpen = $state(false);
  let pageDirection = $state<1 | -1 | 0>(0),
    menuNavigationPending = false;
  let GlassTuner = $state<Component | null>(null);
  // Switching between the settings sections keeps the old page on screen and skips the skeleton and fade.
  const settingsSection = (path?: string) =>
    !!path && /^(\/workspace)?\/(settings(\/(shoes|preferences|site))?|admin\/users)\/?$/.test(path);
  let quietSwap = $state(false);
  let shallowNavigation = $state(false);
  const settingsHeader = provideSettingsHeader();
  const settingsKind = $derived.by(() => {
    if (page.status >= 400) return null;
    const path = page.url.pathname.replace(/^\/workspace/, '').replace(/\/$/, '');
    return path === '/settings'
      ? 'account'
      : path === '/settings/shoes'
        ? 'shoes'
        : path === '/settings/preferences'
          ? 'preferences'
          : path === '/settings/site'
            ? 'site'
            : path === '/admin/users'
              ? 'users'
              : null;
  });
  const receiptSettings = $derived(settingsKind !== null);
  const settingsMeta: Record<
    'account' | 'shoes' | 'preferences' | 'site' | 'users',
    { title: string; description?: string }
  > = {
    account: { title: '设置' },
    shoes: { title: '跑鞋' },
    preferences: { title: '目标与隐私' },
    site: { title: '站点设置', description: '管理站点名称、标语、默认外观和图标。' },
    users: { title: '用户管理', description: '管理账号、登录权限和独立个人展示链接。' },
  };
  const settingsHeaderMeta = $derived.by(() => {
    if (!receiptSettings || !settingsKind) return undefined;
    if (settingsHeader.meta) return settingsHeader.meta;
    const handle = page.data.user?.username ? `@${page.data.user.username}` : '';
    if (settingsKind === 'account') {
      const scope =
        viewContext(page.url.pathname, page.data.user?.is_admin === true).kind === 'workspace'
          ? '个人工作区'
          : page.data.user?.is_admin
            ? '站主管理'
            : '个人设置';
      return [handle, scope].filter(Boolean).join(' · ') || undefined;
    }
    if (settingsKind === 'shoes') return '装备档案 · 跑鞋里程与提醒';
    if (settingsKind === 'preferences') return [handle, '跑量目标与隐私模块'].filter(Boolean).join(' · ');
    if (settingsKind === 'users') return '站主管理 · 账号与展示权限';
    return undefined;
  });
  const settingsColophonLabel = $derived.by(() => {
    if (!receiptSettings || !settingsKind) return '';
    const handle = page.data.user?.username ? `@${page.data.user.username}` : '';
    if (settingsKind === 'account') return ['账户总览', handle].filter(Boolean).join(' · ');
    if (settingsKind === 'shoes') return ['跑鞋档案', settingsHeader.meta].filter(Boolean).join(' · ');
    if (settingsKind === 'preferences') return ['目标与隐私', handle].filter(Boolean).join(' · ');
    if (settingsKind === 'site') return ['站点设置', site.title].filter(Boolean).join(' · ');
    if (settingsKind === 'users') return ['用户管理', settingsHeader.meta || handle].filter(Boolean).join(' · ');
    return '';
  });
  let lastBadgeUserId: string | null = null;
  let lastIsolatedRecordingUserId: string | null = null;
  let lastIsolatedRecordingClaim: ClaimAccountResult | null = null;
  let requestIdentityVerification: (() => void) | null = null;
  let recordingClaimRevoked = false;
  let initialClaimAccountId: string | null = null;
  let initialClaimSettled = false;
  let initialClaimRevision: number | null = null;
  let pendingInitialClaimResolvers: Array<(rev: number | null) => void> = [];
  const recordingClaimRevokedListeners = new Set<() => void>();

  function settleInitialRecordingClaim(accountId: string | null, revision: number | null) {
    initialClaimAccountId = accountId;
    initialClaimSettled = true;
    initialClaimRevision = revision;
    const resolvers = pendingInitialClaimResolvers;
    pendingInitialClaimResolvers = [];
    for (const resolve of resolvers) resolve(revision);
  }

  function revokePageRecordingClaim() {
    recordingClaimRevoked = true;
    lastIsolatedRecordingClaim = null;
    settleInitialRecordingClaim(initialClaimAccountId, null);
    for (const listener of recordingClaimRevokedListeners) listener();
  }

  setContext<RecordingClaimContext>(RECORDING_CLAIM_CONTEXT, {
    waitForInitialClaim(accountId: string) {
      if (!accountId || recordingClaimRevoked) return Promise.resolve(null);
      if (initialClaimSettled) {
        return Promise.resolve(initialClaimAccountId === accountId ? initialClaimRevision : null);
      }
      return new Promise<number | null>((resolve) => {
        pendingInitialClaimResolvers.push((rev) => {
          resolve(recordingClaimRevoked || initialClaimAccountId !== accountId ? null : rev);
        });
      });
    },
    getConfirmedClaimRevision(accountId: string) {
      if (!accountId || recordingClaimRevoked || (page.data.user?.id ?? null) !== accountId) return null;
      return initialClaimAccountId === accountId ? initialClaimRevision : null;
    },
    isRevoked(accountId: string) {
      return recordingClaimRevoked || !accountId || (page.data.user?.id ?? null) !== accountId;
    },
    onRevoked(listener: () => void) {
      recordingClaimRevokedListeners.add(listener);
      return () => {
        recordingClaimRevokedListeners.delete(listener);
      };
    },
  });

  $effect(() => {
    const currentUserId = page.data.user?.id ?? null;
    if (currentUserId !== lastBadgeUserId) {
      lastBadgeUserId = currentUserId;
      settingsHeader.shoeReminderCount = null;
    }
    if (mounted) {
      void ensureAccountCacheIsolation(currentUserId);
      if (currentUserId) {
        if (lastIsolatedRecordingUserId && lastIsolatedRecordingUserId !== currentUserId) {
          abortAllRecordingUploads(lastIsolatedRecordingUserId);
          revokePageRecordingClaim();
        }
        if (recordingClaimRevoked) {
          settleInitialRecordingClaim(currentUserId, null);
          return;
        }
        lastIsolatedRecordingUserId = currentUserId;
        void claimRecordingAccountAtomic(currentUserId, undefined, undefined, { reuseExistingClaim: true })
          .then((claim) => {
            if (recordingClaimRevoked || (page.data.user?.id ?? null) !== currentUserId) {
              settleInitialRecordingClaim(currentUserId, null);
              return;
            }
            if (claim.status === 'claimed') {
              lastIsolatedRecordingClaim = claim;
              settleInitialRecordingClaim(
                currentUserId,
                typeof claim.claimRevision === 'number' ? claim.claimRevision : null,
              );
              void clearNativeAccountSessions({ keepAccountId: currentUserId, claim });
            } else {
              lastIsolatedRecordingClaim = null;
              settleInitialRecordingClaim(currentUserId, null);
              // Another account currently holds ACTIVE_ACCOUNT_KEY: ask the server who owns
              // the live session instead of deleting another account from a potentially stale tab.
              requestIdentityVerification?.();
            }
          })
          .catch(() => {
            settleInitialRecordingClaim(currentUserId, null);
          });
      } else if (lastIsolatedRecordingUserId !== null) {
        // Only clear on an explicit signed-in -> signed-out transition; an anonymous cold start
        // must never silently wipe an interrupted session belonging to a signed-in runner.
        const departingUserId = lastIsolatedRecordingUserId;
        const departingClaim = lastIsolatedRecordingClaim;
        lastIsolatedRecordingUserId = null;
        lastIsolatedRecordingClaim = null;
        revokePageRecordingClaim();
        abortAllRecordingUploads(departingUserId);
        if (departingClaim) {
          void clearStaleAccountGenerationAtomic(departingUserId, {
            expectedActiveAccountId: departingClaim.activeAccountId,
            expectedSavedAt: departingClaim.savedAt ?? undefined,
            expectedClaimRevision: departingClaim.claimRevision,
            maxStaleClaimRevision: departingClaim.claimRevision ?? departingClaim.claimEpoch,
          }).catch(() => {});
        } else {
          void clearAccountRecordingData(departingUserId).catch(() => {});
        }
        void clearNativeAccountSessions({
          keepAccountId: null,
          departingAccountId: departingUserId,
          claim: departingClaim,
        });
      } else {
        settleInitialRecordingClaim(null, null);
      }
    }
  });
  onMount(() => {
    const invalidateShoeBadge = () => {
      if (!settingsKind) settingsHeader.shoeReminderCount = null;
    };
    window.addEventListener('runnote-shoes-changed', invalidateShoeBadge);
    return () => {
      window.removeEventListener('runnote-shoes-changed', invalidateShoeBadge);
    };
  });
  beforeNavigate((navigation) => {
    publicMenuOpen = false;
    shallowNavigation = navigation.shallow;
    quietSwap = settingsSection(navigation.from?.url.pathname) && settingsSection(navigation.to?.url.pathname);
    if (!menuNavigationPending) pageDirection = 0;
    menuNavigationPending = false;
  });
  $effect(() => {
    if (!navigating.to) shallowNavigation = false;
  });
  onMount(initializeTheme);
  onMount(() => installDialogScrollLock());
  onMount(() => installCapacitorBackHandler({ isNavigating: () => !!navigating.to }));
  onMount(() => installCapacitorThemeSync());
  onMount(() => {
    let syncDisposed = false;
    const shouldAutoSyncOnRoute = () => {
      const uid = page.data.user?.id;
      if (syncDisposed || !uid || (typeof navigator !== 'undefined' && navigator.onLine === false)) return false;
      // Never fire private owner sync while browsing someone else's public showcase.
      return viewContext(page.url.pathname, page.data.user?.is_admin === true).kind !== 'public';
    };
    const runBackgroundSync = () => {
      if (!shouldAutoSyncOnRoute()) return;
      const uid = page.data.user!.id;
      const namespace = buildCacheNamespace(uid, 'owner');
      void syncCompanionActivities({ namespace }).then((outcome) => {
        if (syncDisposed) return;
        window.dispatchEvent(new CustomEvent('runnote-cache-updated'));
        if (outcome.status === 'auth_expired') {
          // Keep unsaved form edits and come back here after signing in; a public page without edits stays put.
          if (keepSessionDrafts() || isProtected(page.url.pathname)) redirectToLogin('expired');
        }
      });
    };
    const syncNetwork = () => {
      const nextOffline = typeof navigator !== 'undefined' && navigator.onLine === false;
      const reconnected = offline && !nextOffline;
      offline = nextOffline;
      if (reconnected) {
        runBackgroundSync();
        if (shouldAutoSyncOnRoute()) {
          void flushRecordingUploadQueue({ accountId: page.data.user!.id });
        }
      }
    };
    syncNetwork();
    void ensureAccountCacheIsolation(page.data.user?.id ?? null).then(() => {
      // Auto-sync on mount and mutations inside native Capacitor Companion; standard Web stays
      // quiet until explicit sync or reconnect from offline.
      if (!syncDisposed && !offline && isCapacitorNative()) {
        runBackgroundSync();
      }
    });
    const onActivitiesChanged = () => {
      if (isCapacitorNative()) runBackgroundSync();
    };
    window.addEventListener('online', syncNetwork);
    window.addEventListener('offline', syncNetwork);
    window.addEventListener('runnote-activities-changed', onActivitiesChanged);
    return () => {
      syncDisposed = true;
      window.removeEventListener('online', syncNetwork);
      window.removeEventListener('offline', syncNetwork);
      window.removeEventListener('runnote-activities-changed', onActivitiesChanged);
    };
  });
  onMount(() => {
    if (!import.meta.env.DEV) return;
    let disposed = false;
    void import('#lib/components/LiquidGlassTuner.svelte')
      .then((module) => {
        if (!disposed) GlassTuner = module.default;
      })
      .catch(() => {
        /* The optional dev panel must not block the page. */
      });
    return () => {
      disposed = true;
    };
  });
  const site = $derived(page.data.site ?? SITE_DEFAULTS);
  let logoFailed = $state(false);
  $effect(() => {
    void site.logo_url;
    logoFailed = false;
  });
  const authPage = $derived(/^\/admin\/?$/.test(page.url.pathname) && !page.data.user);
  const appLayout = $derived(
    !authPage &&
      (/^\/(dashboard|activities|footprints|together|records|routes|ai|settings|wellbeing|admin|p|workspace)(\/|$)/.test(
        page.url.pathname,
      ) ||
        page.url.pathname === '/' ||
        page.status >= 400),
  );
  const privateView = $derived(!!page.data.user || isProtected(page.url.pathname));
  const tabBar = $derived(appLayout && !isRecordingRoute(page.url.pathname));
  const exploreSection = $derived(appLayout ? exploreSectionFor(page.url.pathname) : null);
  setContext(VIEW_CONTEXT, () => {
    const context = viewContext(page.url.pathname, page.data.user?.is_admin === true);
    // A missing personal showcase 404 keeps the shell, but must not advertise that user's links.
    if (context.kind === 'public' && !page.data.showcase) return viewContext('/', page.data.user?.is_admin === true);
    return context;
  });
  const description = $derived(pageDescription(page.url.pathname, page.status, site.description));
  const noindex = $derived(pageNoindex(page.url.pathname, page.status));
  const routeLoading = $derived(
    !!navigating.to &&
      !shallowNavigation &&
      !navigating.shallow &&
      !navigating.willUnload &&
      navigating.to.url.pathname !== page.url.pathname &&
      !(settingsSection(page.url.pathname) && settingsSection(navigating.to.url.pathname)),
  );
  async function logout() {
    if (busy) return;
    busy = true;
    message = '';
    const departingUserId = page.data.user?.id ?? null;
    const snapshotBeforeLogout = departingUserId ? await getActiveRecordingAccountSnapshot().catch(() => null) : null;
    const clearDepartingAccount = async () => {
      if (!departingUserId) {
        await clearPrivateRecordingData().catch(() => {});
        return;
      }
      if (snapshotBeforeLogout) {
        await clearStaleAccountGenerationAtomic(departingUserId, {
          expectedActiveAccountId: snapshotBeforeLogout.activeAccountId,
          expectedSavedAt: snapshotBeforeLogout.savedAt ?? undefined,
          expectedClaimRevision: snapshotBeforeLogout.claimRevision,
          maxStaleClaimRevision:
            snapshotBeforeLogout.activeAccountId === departingUserId
              ? (snapshotBeforeLogout.claimRevision ?? snapshotBeforeLogout.claimEpoch)
              : snapshotBeforeLogout.claimEpoch,
        }).catch(() => {});
        return;
      }
      await clearAccountRecordingData(departingUserId).catch(() => {});
    };
    const nativeLogoutScope = {
      keepAccountId: null,
      departingAccountId: departingUserId,
      claim: snapshotBeforeLogout,
    };
    abortAllRecordingUploads(departingUserId ?? undefined);
    try {
      await authWrite('logout', {});
      revokePageRecordingClaim();
      await clearPrivateOfflineCache();
      await clearDepartingAccount();
      await clearNativeAccountSessions(nativeLogoutScope);
      clearHealthGrantHistory();
      clearAllSessionDrafts();
      if (typeof BroadcastChannel !== 'undefined') {
        const ch = new BroadcastChannel('runnote-auth');
        ch.postMessage('account-changed');
        ch.close();
      }
      checking = true;
      window.location.assign(viewContext(page.url.pathname).kind === 'workspace' ? '/' : page.url.pathname);
    } catch (cause) {
      if (cause instanceof AuthError && cause.status === 401) {
        revokePageRecordingClaim();
        abortAllRecordingUploads(departingUserId ?? undefined);
        await clearPrivateOfflineCache();
        await clearDepartingAccount();
        await clearNativeAccountSessions(nativeLogoutScope);
        clearHealthGrantHistory();
        clearAllSessionDrafts();
        checking = true;
        window.location.replace('/admin?reason=changed');
        return;
      }
      message = cause instanceof Error ? cause.message : '退出失败，请重试';
      busy = false;
    }
  }
  onMount(() => {
    mounted = true;
    let inFlight = false,
      pending = false,
      disposed = false,
      preemptRetries = 0,
      // Set by another tab's logout or account switch: the session ended on purpose, so drafts are dropped.
      accountChangeSignalled = false;
    const channel = typeof BroadcastChannel === 'undefined' ? null : new BroadcastChannel('runnote-auth');
    async function verifyIdentity() {
      if (disposed || busy) return;
      // While the device is explicitly offline and the session was already loaded, allow viewing
      // cached read-only pages; reconnect immediately re-verifies against the server.
      if (typeof navigator !== 'undefined' && navigator.onLine === false && page.data.user) {
        checking = false;
        return;
      }
      if (inFlight) {
        pending = true;
        return;
      }
      inFlight = true;
      pending = false;
      message = '';
      try {
        const snapshotBeforeVerify = await getActiveRecordingAccountSnapshot().catch(() => null);
        const current = await readSession();
        if (disposed || busy || pending) return;
        if ((current?.id ?? null) !== (page.data.user?.id ?? null)) {
          revokePageRecordingClaim();
          const staleUserId = page.data.user?.id ?? null;
          // The session simply ran out (no other account, no logout broadcast): keep unsaved form edits
          // first, while the page still belongs to that account, so signing in again restores them.
          const expired = !current && !!staleUserId && !accountChangeSignalled;
          const keptDrafts = expired && keepSessionDrafts();
          if (staleUserId) {
            abortAllRecordingUploads(staleUserId);
            if (snapshotBeforeVerify) {
              const guard: StaleGenerationGuard = {
                expectedActiveAccountId: snapshotBeforeVerify.activeAccountId,
                expectedSavedAt: snapshotBeforeVerify.savedAt ?? undefined,
                expectedClaimRevision: snapshotBeforeVerify.claimRevision,
                maxStaleClaimRevision:
                  snapshotBeforeVerify.activeAccountId === staleUserId
                    ? (snapshotBeforeVerify.claimRevision ?? snapshotBeforeVerify.claimEpoch)
                    : snapshotBeforeVerify.claimEpoch,
              };
              const cleanup = await clearStaleAccountGenerationAtomic(staleUserId, guard).catch(() => null);
              if (cleanup?.status === 'aborted' && cleanup.activeAccountId === staleUserId) {
                if (preemptRetries < 3) {
                  preemptRetries += 1;
                  pending = true;
                  return;
                }
                preemptRetries = 0;
                checking = true;
                identityBlocked = true;
                message = '检测到并发账号重新登录，请刷新页面确认当前登录状态';
                return;
              }
            }
          }
          preemptRetries = 0;
          await clearPrivateOfflineCache();
          await clearNativeAccountSessions(
            nativeIdentityCleanupScope(current?.id ?? null, staleUserId, snapshotBeforeVerify),
          );
          clearHealthGrantHistory();
          if (current?.id) purgeForeignSessionDrafts(current.id);
          else if (!expired) clearAllSessionDrafts();
          identityBlocked = true;
          if (expired && (keptDrafts || isProtected(page.url.pathname))) redirectToLogin('expired');
          else if (isProtected(page.url.pathname) && !current) redirectToLogin('changed', null);
          else window.location.reload();
          return;
        }
        accountChangeSignalled = false;
        if (current?.id) {
          let reconciled: Awaited<ReturnType<typeof reconcileVerifiedRecordingAccount>> | null = null;
          try {
            reconciled = await reconcileVerifiedRecordingAccount({
              accountId: current.id,
              verifySession: () => readSession(),
            });
          } catch (reconcileError) {
            if (!(reconcileError instanceof RecordingPersistenceError)) {
              throw reconcileError;
            }
            // IndexedDB unavailable: do not block the page or wipe native handoff data.
          }
          if (disposed || busy) return;
          if (reconciled?.status === 'stale') {
            revokePageRecordingClaim();
            preemptRetries = 0;
            abortAllRecordingUploads(current.id);
            await clearPrivateOfflineCache();
            await clearNativeAccountSessions(
              nativeIdentityCleanupScope(reconciled.confirmedAccountId, current.id, snapshotBeforeVerify),
            );
            clearHealthGrantHistory();
            identityBlocked = true;
            if (isProtected(page.url.pathname) && !reconciled.confirmedAccountId) {
              redirectToLogin('changed', null);
            } else {
              window.location.reload();
            }
            return;
          }
          if (reconciled?.status === 'preempted') {
            if (preemptRetries < 3) {
              preemptRetries += 1;
              pending = true;
              return;
            }
            preemptRetries = 0;
            checking = true;
            identityBlocked = true;
            message = '检测到并发账号切换，请刷新页面确认当前登录状态';
            return;
          }
          preemptRetries = 0;
          if (reconciled?.status === 'active') {
            const snap = await getActiveRecordingAccountSnapshot().catch(() => null);
            if (!recordingClaimRevoked && initialClaimRevision === null) {
              if (
                !disposed &&
                !busy &&
                !recordingClaimRevoked &&
                (page.data.user?.id ?? null) === current.id &&
                snap?.activeAccountId === current.id &&
                typeof snap.claimRevision === 'number' &&
                snap.claimEpoch <= snap.claimRevision
              ) {
                settleInitialRecordingClaim(current.id, snap.claimRevision);
              }
            }
            void clearNativeAccountSessions({ keepAccountId: current.id, claim: snap });
          }
        }
        if (disposed || busy || pending) return;
        identityBlocked = false;
        checking = false;
        if (current?.id && !offline && viewContext(page.url.pathname, current.is_admin === true).kind !== 'public') {
          void rearmScheduledRecordingUpload({ accountId: current.id }).catch(() => {});
        }
      } catch (cause) {
        // Fail closed when online or server-side verification errors occur.
        if (page.data.user || isProtected(page.url.pathname)) {
          checking = true;
          identityBlocked = true;
          message = cause instanceof Error ? cause.message : '无法确认登录状态';
        } else {
          checking = false;
        }
      } finally {
        inFlight = false;
        if (pending && !disposed && !busy) void verifyIdentity();
      }
    }
    requestIdentityVerification = () => {
      void verifyIdentity();
    };
    const visible = () => {
      if (document.visibilityState === 'visible') void verifyIdentity();
    };
    const restored = (event: PageTransitionEvent) => {
      if (event.persisted) void verifyIdentity();
    };
    if (channel) {
      channel.onmessage = (event) => {
        if (isAccountChangeAuthBroadcast(event.data)) {
          accountChangeSignalled = true;
          revokePageRecordingClaim();
          abortAllRecordingUploads(page.data.user?.id ?? undefined);
          checking = true;
        }
        void verifyIdentity();
      };
      channel.postMessage('check');
    }
    window.addEventListener('focus', verifyIdentity);
    window.addEventListener('online', verifyIdentity);
    window.addEventListener('pageshow', restored);
    document.addEventListener('visibilitychange', visible);
    const timer = window.setInterval(() => {
      if (document.visibilityState === 'visible') void verifyIdentity();
    }, 60000);
    return () => {
      disposed = true;
      requestIdentityVerification = null;
      channel?.close();
      clearInterval(timer);
      window.removeEventListener('focus', verifyIdentity);
      window.removeEventListener('online', verifyIdentity);
      window.removeEventListener('pageshow', restored);
      document.removeEventListener('visibilitychange', visible);
    };
  });
</script>

<svelte:window
  onkeydown={(event) => {
    if (event.key === 'Escape' && publicMenuOpen) publicMenuOpen = false;
  }}
/>
<svelte:head
  ><meta name="description" content={description} />{#if noindex}<meta
      name="robots"
      content="noindex,nofollow"
    />{/if}</svelte:head
>
<a href="#main" class="skip-link">跳转到主要内容</a>
<div
  use:liquidGlass
  class:app-shell={appLayout}
  class:public-shell={!appLayout}
  class="sport-theme"
  data-tabbar={tabBar ? '' : undefined}
>
  <header data-auth-ready={mounted}>
    {#if appLayout}
      <AppNavigation
        pathname={page.url.pathname}
        user={page.data.user}
        profile={page.data.showcase}
        {checking}
        {busy}
        {mounted}
        {identityBlocked}
        sports
        onlogout={logout}
        onnav={(direction) => {
          menuNavigationPending = true;
          pageDirection = direction;
        }}
      />
    {:else}
      <div class="public-header">
        <a href="/" class="brand"
          >{#if site.logo_url && !logoFailed}<img
              class="brand-mark brand-logo"
              src={site.logo_url}
              alt=""
              width="32"
              height="32"
              onerror={() => {
                logoFailed = true;
              }}
            />{:else}<span class="brand-mark" aria-hidden="true">{brandInitial(site.title)}</span>{/if}<span
            class="brand-name">{site.title}</span
          ></a
        >
        <nav aria-label="主要导航" class="public-navigation">
          <ThemeToggle compact />
          <a href="/together" class="public-activities">一起跑步</a>
          {#if page.data.user}<a href="/" data-sveltekit-reload class="button-secondary public-account-action"
              >我的运动统计</a
            >{#if !checking}<button
                type="button"
                onclick={logout}
                disabled={busy || !mounted}
                class="button-secondary public-account-action">{busy ? '退出中…' : '退出登录'}</button
              >{/if}
          {:else}<a href="/activities" data-sveltekit-reload class="public-activities">跑步记录</a
            >{#if !authPage && !checking}<a href="/admin" class="button-secondary public-account-action">登录</a
              >{/if}{/if}
          <button
            type="button"
            class="nav-toggle public-menu-toggle"
            aria-expanded={publicMenuOpen}
            aria-controls="public-mobile-menu"
            aria-label={publicMenuOpen ? '关闭导航' : '打开导航'}
            onclick={() => {
              publicMenuOpen = !publicMenuOpen;
            }}
          >
            <svg
              viewBox="0 0 24 24"
              width="20"
              height="20"
              fill="none"
              stroke="currentColor"
              stroke-width="1.7"
              aria-hidden="true"
              ><path d={publicMenuOpen ? 'm6 6 12 12 M6 18 18 6' : 'M4 6h16 M4 12h16 M4 18h16'} /></svg
            ><span>导航</span>
          </button>
        </nav>
        <span class="sr-only" data-testid="current-user"
          >{checking ? '正在确认身份…' : page.data.user ? `已登录：${page.data.user.email}` : '未登录'}</span
        >
      </div>
      {#if publicMenuOpen}
        <nav id="public-mobile-menu" class="public-mobile-menu" aria-label="公开页面导航">
          <a href="/together" class="nav-link">一起跑步</a>
          {#if page.data.user}
            <a href="/" data-sveltekit-reload class="nav-link">我的运动统计</a>
            {#if !checking}<button
                type="button"
                class="nav-link rn-menu-option public-menu-logout"
                onclick={logout}
                disabled={busy || !mounted}>{busy ? '退出中…' : '退出登录'}</button
              >{/if}
          {:else}<a href="/activities" data-sveltekit-reload class="nav-link">跑步记录</a>{#if !authPage && !checking}<a
                href="/admin"
                class="nav-link">登录</a
              >{/if}{/if}
        </nav>
      {/if}
    {/if}
  </header>
  <div class="content-column">
    {#if navigating.to && !shallowNavigation && !navigating.shallow && !navigating.willUnload}<div
        class="navigation-progress"
        role="status"
        data-testid="navigation-progress"
      >
        <span class="sr-only">正在加载页面…</span>
      </div>{/if}
    <main
      id="main"
      tabindex="-1"
      class="page-content"
      class:auth-content={authPage}
      aria-busy={!!navigating.to && !shallowNavigation && !navigating.shallow}
    >
      {#if offline}<div class="mb-5" data-testid="offline-banner">
          <FeedbackState kind="error" title="当前处于离线模式，可浏览已缓存数据，恢复网络后将自动同步。" />
        </div>{/if}
      {#if message || page.data.authError || (page.data.showcaseError && page.status < 400)}<div class="mb-5">
          <FeedbackState kind="error" title={message || page.data.authError || page.data.showcaseError || ''} />
        </div>{/if}
      {#if checking && privateView}
        <FeedbackState kind="loading" title="正在确认登录状态。若检查失败，请刷新重试。" />
      {/if}
      {#if !(identityBlocked && privateView)}
        {#if routeLoading}<div data-testid="navigation-skeleton"><PageSkeleton /></div>{/if}
        {#if receiptSettings && settingsKind}
          {#snippet settingsAction()}
            {#if settingsHeader.action}
              <button
                id={settingsHeader.action.id}
                type="button"
                class={settingsHeader.action.variant === 'primary' ? 'button-primary' : 'button-secondary'}
                disabled={settingsHeader.action.disabled}
                onclick={settingsHeader.action.onclick}>{settingsHeader.action.label}</button
              >
            {/if}
          {/snippet}
          {#snippet settingsColophon()}
            <div class="receipt-colophon" data-testid="settings-colophon">
              <PerforatedDivider variant="plain" class="colophon-rule" />
              <div class="colophon-meta">
                <span>设置档案</span>
                <span>{settingsColophonLabel}</span>
              </div>
            </div>
          {/snippet}
          <div
            class="editorial-page receipt-settings settings-header-shell"
            hidden={routeLoading || (checking && privateView)}
            inert={routeLoading || (checking && privateView)}
          >
            <ReceiptSurface variant="sheet" serrated punched testId="settings-receipt" footer={settingsColophon}>
              {#snippet header()}
                <PageHeader
                  title={settingsMeta[settingsKind].title}
                  meta={settingsHeaderMeta}
                  description={settingsMeta[settingsKind].description}
                  actions={settingsHeader.action ? settingsAction : undefined}
                >
                  {#snippet footer()}<SettingsTabs current={settingsKind} />{/snippet}
                </PageHeader>
              {/snippet}
              <!-- Preserve file inputs and drafts across successful focus/session checks. -->
              {#key page.url.pathname}<div
                  class="page-reveal"
                  class:quiet-swap={quietSwap}
                  class:page-enter-up={pageDirection === 1}
                  class:page-enter-down={pageDirection === -1}
                >
                  {@render children()}
                </div>{/key}
              {#if settingsKind === 'account' && page.data.user && !checking}
                <div class="mobile-account-slot">
                  <PerforatedDivider variant="notched" />
                  <MobileAccountLinks user={page.data.user} {busy} {mounted} onlogout={logout} />
                </div>
              {/if}
            </ReceiptSurface>
          </div>
        {:else}
          {#if exploreSection}<div hidden={routeLoading} inert={routeLoading}>
              <ExploreTabs current={exploreSection} />
            </div>{/if}
          <!-- Preserve file inputs and drafts across successful focus/session checks. -->
          {#key page.url.pathname}<div
              class="page-reveal"
              class:quiet-swap={quietSwap}
              class:page-enter-up={pageDirection === 1}
              class:page-enter-down={pageDirection === -1}
              hidden={routeLoading || (checking && privateView)}
              inert={routeLoading || (checking && privateView)}
            >
              {@render children()}
            </div>{/key}
        {/if}
      {/if}
    </main>
    <footer class="app-footer">
      {#if appLayout && !page.data.user && !checking}<div class="app-footer-controls" data-testid="footer-controls">
          <ThemeToggle compact /><a href="/admin" class="button-secondary">登录</a>
        </div>{/if}
      <span>{site.title}</span>{#if site.footer_tagline}<span>{site.footer_tagline}</span>{/if}
      <div class="app-footer-links">
        <a class="app-footer-link" href="/privacy">隐私政策</a>
        <a
          class="app-footer-link"
          href={PROJECT_URL}
          target="_blank"
          rel="noopener noreferrer"
          aria-label="在 GitHub 上查看项目源码（在新窗口打开）"
          ><svg viewBox="0 0 16 16" width="16" height="16" fill="currentColor" aria-hidden="true"
            ><path
              d="M8 0C3.58 0 0 3.58 0 8c0 3.54 2.29 6.53 5.47 7.59.4.07.55-.17.55-.38 0-.19-.01-.82-.01-1.49-2.01.37-2.53-.49-2.69-.94-.09-.23-.48-.94-.82-1.13-.28-.15-.68-.52-.01-.53.63-.01 1.08.58 1.23.82.72 1.21 1.87.87 2.33.66.07-.52.28-.87.51-1.07-1.78-.2-3.64-.89-3.64-3.95 0-.87.31-1.59.82-2.15-.08-.2-.36-1.02.08-2.12 0 0 .67-.21 2.2.82.64-.18 1.32-.27 2-.27.68 0 1.36.09 2 .27 1.53-1.04 2.2-.82 2.2-.82.44 1.1.16 1.92.08 2.12.51.56.82 1.27.82 2.15 0 3.07-1.87 3.75-3.65 3.95.29.25.54.73.54 1.48 0 1.07-.01 1.93-.01 2.2 0 .21.15.46.55.38A8.013 8.013 0 0016 8c0-4.42-3.58-8-8-8z"
            /></svg
          >GitHub</a
        >
      </div>
    </footer>
  </div>
  <!-- Outside the sticky header: its scroll-away transform would otherwise carry this fixed bar with it. -->
  {#if tabBar}<MobileTabBar pathname={page.url.pathname} user={page.data.user} />{/if}
  {#if GlassTuner}<GlassTuner />{/if}
</div>
