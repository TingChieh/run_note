import { afterEach, describe, expect, it, vi } from 'vitest';
import { authWrite, buildLoginRedirectUrl, loginRedirectPending, readSession, redirectToLogin, safeNext, changePassword, changeUsername, usernameAvailableAt } from '../../src/lib/api/auth';

const envelope = (data: unknown) => Response.json({ data, error: null, meta: { request_id: 'test' } });
describe('authentication boundary', () => {
  it('obtains current CSRF with cookies before every write, never reuses identity tokens', async () => {
    let token = 0;
    const fetcher: typeof fetch = async (input, init) => {
      expect(init?.credentials).toBe('same-origin');
      expect(init?.cache).toBe('no-store');
      if (input === '/api/v1/auth/csrf') return envelope({ csrf_token: `csrf-${++token}` });
      expect(input).toBe('/api/v1/auth/login');
      expect(new Headers(init?.headers).get('X-CSRF-Token')).toBe(`csrf-${token}`);
      expect(new Headers(init?.headers).has('Origin')).toBe(false);
      expect(JSON.parse(init?.body as string)).toEqual({ email: 'a@example.com', password: 'long-password' });
      return envelope({ user: { id: `user-${token}`, email: 'a@example.com', username: 'runner', display_name: '跑者', timezone: 'UTC', created_at: '2026-10-16T00:00:00Z', bio: '', profile_is_public: false, is_admin: false, showcase_enabled: false, together_allowed: false, together_enabled: false, wellbeing_allowed: true, wellbeing_enabled: true }, csrf_token: 'rotated' });
    };
    expect(await authWrite('login', { email: 'a@example.com', password: 'long-password' }, fetcher)).toMatchObject({ user: { id: 'user-1' } });
    expect(await authWrite('login', { email: 'a@example.com', password: 'long-password' }, fetcher)).toMatchObject({ user: { id: 'user-2' } });
  });
  it('fails closed on CSRF failure without resubmitting the write', async () => {
    let writes = 0;
    const fetcher: typeof fetch = async input => {
      if (input === '/api/v1/auth/csrf') return envelope({ csrf_token: 'fresh' });
      writes++;
      return Response.json({ data: null, error: { code: 'CSRF_FAILED', message: '请求来源或CSRF令牌不合法' } }, { status: 403 });
    };
    await expect(authWrite('logout', {}, fetcher)).rejects.toThrow('请求来源或CSRF令牌不合法');
    expect(writes).toBe(1);
  });
  it('treats expired credentials as anonymous but distinguishes a backend outage', async () => {
    await expect(readSession(async () => Response.json({ error: { code: 'AUTH_REQUIRED', message: '请先登录' } }, { status: 401 }))).resolves.toBeNull();
    await expect(readSession(async () => Response.json({ error: { code: 'AUTH_UNAVAILABLE', message: '认证配置未就绪' } }, { status: 503 }))).rejects.toThrow('认证配置未就绪');
  });
  it('reports rate-limit wait and invalid responses without returning a user', async () => {
    await expect(readSession(async () => new Response('gateway', { status: 502 }))).rejects.toThrow('无效响应');
    await expect(authWrite('login', {}, async () => Response.json({ error: { code: 'AUTH_RATE_LIMITED', message: '请求过于频繁' } }, { status: 429, headers: { 'Retry-After': '20' } }))).rejects.toThrow('20 秒');
  });
  it('rejects session identities without explicit permissions', async () => {
    await expect(readSession(async () => envelope({user: {id:'old-user'}}))).rejects.toThrow('身份无效');
  });
  it('only allows local paths after authentication', () => {
    expect(safeNext(null)).toBe('/');
    expect(safeNext('/settings?tab=me')).toBe('/settings?tab=me');
    expect(safeNext('/dashboard?year=2026')).toBe('/dashboard?year=2026');
    for (const value of ['https://evil.example', '//evil.example', '/\\evil.example', '/login', '/register', '/api/v1/me', '/%2f%2fevil.example', '/settings\n']) expect(safeNext(value)).toBe('/');
    // Percent-encoding is allowed in the query and fragment only, and must be well formed.
    expect(safeNext('/activities?tag=%E6%99%A8%E8%B7%91')).toBe('/activities?tag=%E6%99%A8%E8%B7%91');
    expect(safeNext('/activities?next=%2F%2Fevil.example#%E6%99%A8')).toBe('/activities?next=%2F%2Fevil.example#%E6%99%A8');
    for (const value of ['/%2F%2Fevil.example?x=1', '/%5cevil.example', '/activities%3Fx', '/activities?tag=%E6%9', '/activities?tag=%zz', '/activities#%', '/admin/users?tag=%E6%99%A8', '/admin%2Fusers']) expect(safeNext(value)).toBe('/');
  });
  it('builds safe login redirect URLs with reason and next target', () => {
    expect(buildLoginRedirectUrl('expired', '/settings/preferences')).toBe(
      '/admin?reason=expired&next=%2Fsettings%2Fpreferences',
    );
    expect(buildLoginRedirectUrl('expired', '/workspace/records/recap?year=2025')).toBe(
      '/admin?reason=expired&next=%2Fworkspace%2Frecords%2Frecap%3Fyear%3D2025',
    );
    expect(buildLoginRedirectUrl('expired', '/activities?tag=%E6%99%A8%E8%B7%91')).toBe(
      '/admin?reason=expired&next=%2Factivities%3Ftag%3D%25E6%2599%25A8%25E8%25B7%2591',
    );
    // A malformed escape in the query keeps only the path; an escape in the path drops next entirely.
    expect(buildLoginRedirectUrl('expired', '/activities?tag=%zz')).toBe('/admin?reason=expired&next=%2Factivities');
    expect(buildLoginRedirectUrl('expired', '/p/%E6%99%A8/activities?x=1')).toBe('/admin?reason=expired');
    expect(buildLoginRedirectUrl('expired', '/admin/users')).toBe('/admin?reason=expired');
    expect(buildLoginRedirectUrl('expired', 'https://evil.example/steal')).toBe('/admin?reason=expired');
    expect(buildLoginRedirectUrl('expired', null)).toBe('/admin?reason=expired');
    expect(buildLoginRedirectUrl('changed', '/wellbeing')).toBe('/admin?reason=changed&next=%2Fwellbeing');
  });
});

describe('own password change', () => { it('uses CSRF and rejects invalid confirmation', async () => { const calls: string[]=[]; await expect(changePassword('current-long-pass','new-long-password',async (input,init)=>{ calls.push(String(input)); if(String(input).endsWith('/csrf')) return envelope({csrf_token:'fresh'}); expect(init?.method).toBe('PATCH'); expect(new Headers(init?.headers).get('X-CSRF-Token')).toBe('fresh'); return envelope({password_changed:false}); })).rejects.toThrow(); expect(calls).toEqual(['/api/v1/auth/csrf','/api/v1/me/password']); }); });

describe('username change', () => {
  it('calculates the 30 day boundary', () => {
    expect(usernameAvailableAt('2026-01-01T00:00:00Z')).toBe(Date.parse('2026-01-31T00:00:00Z'));
    expect(usernameAvailableAt(null)).toBeNull();
  });
  it('gets CSRF and validates the returned identity', async () => {
    const calls: string[] = [];
    await expect(changeUsername('runner_new', async (input, init) => {
      calls.push(String(input));
      if (String(input).endsWith('/csrf')) return envelope({csrf_token:'fresh'});
      expect(new Headers(init?.headers).get('X-CSRF-Token')).toBe('fresh');
      expect(JSON.parse(init?.body as string)).toEqual({username:'runner_new'});
      return envelope({id:'1',email:'a',username:'runner_new',username_changed_at:'bad',display_name:'a',timezone:'UTC',created_at:'2026-01-01',bio:'',is_admin:false,showcase_enabled:false,profile_is_public:false});
    })).rejects.toThrow('身份无效');
    expect(calls).toEqual(['/api/v1/auth/csrf','/api/v1/me/username']);
  });
  describe('redirectToLogin', () => {
    afterEach(() => vi.unstubAllGlobals());
    it('navigates once per page, and again after a cancelled unload or a back/forward restore', () => {
      const replace = vi.fn();
      type Listener = (event: { persisted?: boolean; defaultPrevented?: boolean }) => void;
      const listeners: { type: string; listener: Listener }[] = [];
      const fire = (type: string, event: Parameters<Listener>[0]) => {
        for (const entry of listeners.filter((item) => item.type === type)) entry.listener(event);
        listeners.splice(0, listeners.length, ...listeners.filter((item) => item.type !== type));
      };
      vi.stubGlobal('window', {
        location: { pathname: '/wellbeing', search: '', replace },
        addEventListener: (type: string, listener: Listener) => listeners.push({ type, listener }),
      });
      expect(loginRedirectPending()).toBe(false);
      redirectToLogin('expired');
      redirectToLogin('expired');
      redirectToLogin('changed', null);
      expect(replace).toHaveBeenCalledTimes(1);
      expect(replace).toHaveBeenCalledWith('/admin?reason=expired&next=%2Fwellbeing');
      expect(loginRedirectPending()).toBe(true);

      // An unload nobody cancelled keeps the lock; one cancelled at a "leave site?" prompt releases it.
      fire('beforeunload', { defaultPrevented: false });
      redirectToLogin('expired');
      expect(replace).toHaveBeenCalledTimes(1);
      fire('pageshow', { persisted: true });
      redirectToLogin('expired');
      expect(replace).toHaveBeenCalledTimes(2);
      fire('beforeunload', { defaultPrevented: true });
      expect(loginRedirectPending()).toBe(false);
      redirectToLogin('changed', null);
      expect(replace).toHaveBeenCalledTimes(3);
      expect(replace).toHaveBeenLastCalledWith('/admin?reason=changed');
    });
  });
});
