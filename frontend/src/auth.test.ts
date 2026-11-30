import { AxiosError, AxiosHeaders, type AxiosAdapter, type InternalAxiosRequestConfig } from 'axios';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { SESSION_REFRESHED, api, waitText } from './auth';

/** JWT finto con la sola scadenza (la firma non viene controllata dal frontend). */
function jwt(expSeconds: number) {
  const body = btoa(JSON.stringify({ exp: expSeconds })).replace(/=+$/, '');
  return `h.${body}.s`;
}

function reply(config: InternalAxiosRequestConfig, status: number, data: unknown) {
  const response = { status, statusText: '', headers: {}, config, data };
  if (status >= 400) {
    return Promise.reject(new AxiosError(`HTTP ${status}`, String(status), config, undefined, response));
  }
  return Promise.resolve(response);
}

const originalAdapter = api.defaults.adapter;
afterEach(() => {
  api.defaults.adapter = originalAdapter;
});

describe('rinnovo automatico della sessione', () => {
  it('con un 401 rinnova una sola volta (anche per richieste parallele) e ripete con il nuovo token', async () => {
    const calls: string[] = [];
    let refreshes = 0;
    const adapter: AxiosAdapter = config => {
      const auth = String(new AxiosHeaders(config.headers).get('Authorization') ?? '');
      calls.push(`${config.url} ${auth}`);
      if (config.url === '/auth/refresh') {
        refreshes++;
        return reply(config, 200, { id: 'u1', email: 'a@b.it', accessToken: jwt(2_000_000_000), tokenType: 'Bearer', emailVerified: true });
      }
      return auth.endsWith(jwt(2_000_000_000)) ? reply(config, 200, { ok: true }) : reply(config, 401, { error: 'SESSION_REVOKED' });
    };
    api.defaults.adapter = adapter;
    const refreshed = vi.fn();
    window.addEventListener(SESSION_REFRESHED, refreshed);

    const headers = { headers: { Authorization: 'Bearer vecchio' } };
    const [a, b] = await Promise.all([api.get('/overview', headers), api.get('/measurements', headers)]);

    expect(a.data).toEqual({ ok: true });
    expect(b.data).toEqual({ ok: true });
    expect(refreshes).toBe(1);
    expect(refreshed).toHaveBeenCalledTimes(1);
    expect((refreshed.mock.calls[0][0] as CustomEvent).detail).toMatchObject({ id: 'u1', emailVerified: true });
    window.removeEventListener(SESSION_REFRESHED, refreshed);
  });

  it('se il rinnovo fallisce restituisce il 401 originale; login e richieste anonime non si rinnovano', async () => {
    const urls: string[] = [];
    api.defaults.adapter = config => {
      urls.push(String(config.url));
      return reply(config, 401, { error: config.url === '/auth/refresh' ? 'INVALID_REFRESH' : 'INVALID_CREDENTIALS' });
    };

    await expect(api.get('/overview', { headers: { Authorization: 'Bearer x' } })).rejects.toMatchObject({
      response: { status: 401, data: { error: 'INVALID_CREDENTIALS' } },
    });
    expect(urls).toEqual(['/overview', '/auth/refresh']);

    urls.length = 0;
    await expect(api.post('/auth/login', {})).rejects.toBeTruthy();
    expect(urls).toEqual(['/auth/login']);
  });

  it('formatta le attese', () => {
    expect(waitText(30)).toBe('tra un minuto');
    expect(waitText(601)).toBe('tra 11 minuti');
  });
});
