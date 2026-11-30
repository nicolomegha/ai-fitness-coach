import axios, { type InternalAxiosRequestConfig } from 'axios';

/** Sessione dell'utente autenticato. Il token di accesso resta nella scheda; il rinnovo usa un cookie HttpOnly. */
export type Session = {
  id: string;
  email: string;
  token: string;
  /** Scadenza del token in millisecondi (epoch). */
  expiresAt: number;
  emailVerified?: boolean;
};

type LoginResponse = {
  id: string;
  email: string;
  accessToken: string;
  tokenType: string;
  emailVerified?: boolean;
};

const STORAGE_KEY = 'formaai.session';
const FALLBACK_TTL_MS = 15 * 60 * 1000;

export const api = axios.create({ baseURL: '/api/v1' });

/** Evento globale: il backend ha rifiutato una richiesta per mancanza del consenso ai dati sulla salute. */
export const CONSENT_REQUIRED = 'formaai:consent-required';
/** Evento globale: la sessione è stata rinnovata (detail: la nuova Session). */
export const SESSION_REFRESHED = 'formaai:session-refreshed';

type RetriableConfig = InternalAxiosRequestConfig & { _retried?: boolean };

api.interceptors.response.use(undefined, async err => {
  if (!axios.isAxiosError(err)) return Promise.reject(err);
  const status = err.response?.status;
  if (status === 403 && (err.response?.data as { error?: string } | undefined)?.error === 'CONSENT_REQUIRED') {
    window.dispatchEvent(new Event(CONSENT_REQUIRED));
  }
  // Token di accesso scaduto o revocato: si rinnova una volta con il cookie e si ripete la richiesta.
  const config = err.config as RetriableConfig | undefined;
  const authorized = Boolean(config?.headers?.Authorization);
  if (status === 401 && config && authorized && !config._retried && !String(config.url ?? '').startsWith('/auth/')) {
    config._retried = true;
    try {
      const next = await refreshSession();
      config.headers.Authorization = `Bearer ${next.token}`;
      return api.request(config);
    } catch {
      // Rinnovo non riuscito: l'errore originale arriva al chiamante, che chiude la sessione.
    }
  }
  return Promise.reject(err);
});

/** Legge il campo `exp` (secondi) dal payload del JWT, senza verificarne la firma. */
function readExpiry(token: string): number | null {
  try {
    const payload = token.split('.')[1];
    const json = atob(payload.replace(/-/g, '+').replace(/_/g, '/'));
    const exp = JSON.parse(json).exp;
    return typeof exp === 'number' ? exp * 1000 : null;
  } catch {
    return null;
  }
}

function toSession(data: LoginResponse): Session {
  return {
    id: data.id,
    email: data.email,
    token: data.accessToken,
    expiresAt: readExpiry(data.accessToken) ?? Date.now() + FALLBACK_TTL_MS,
    emailVerified: data.emailVerified,
  };
}

// sessionStorage: il token di accesso sparisce alla chiusura della scheda; la sessione si riprende dal cookie.
export function loadSession(): Session | null {
  try {
    const raw = sessionStorage.getItem(STORAGE_KEY);
    if (!raw) return null;
    const session = JSON.parse(raw) as Session;
    if (!session.token || session.expiresAt <= Date.now()) {
      sessionStorage.removeItem(STORAGE_KEY);
      return null;
    }
    return session;
  } catch {
    return null;
  }
}

export function saveSession(session: Session) {
  try {
    sessionStorage.setItem(STORAGE_KEY, JSON.stringify(session));
  } catch {
    // Storage non disponibile (es. navigazione privata): la sessione resta solo in memoria.
  }
}

export function clearSession() {
  try {
    sessionStorage.removeItem(STORAGE_KEY);
  } catch {
    // Ignora: niente da rimuovere.
  }
}

let refreshing: Promise<Session> | null = null;

/**
 * Nuovo token di accesso dal cookie di rinnovo. Più richieste insieme condividono lo stesso rinnovo: il cookie
 * cambia a ogni uso e un secondo rinnovo con quello vecchio chiuderebbe la sessione.
 */
export function refreshSession(): Promise<Session> {
  if (!refreshing) {
    refreshing = api
      .post<LoginResponse>('/auth/refresh')
      .then(({ data }) => {
        const next = toSession(data);
        saveSession(next);
        window.dispatchEvent(new CustomEvent<Session>(SESSION_REFRESHED, { detail: next }));
        return next;
      })
      .finally(() => {
        refreshing = null;
      });
  }
  return refreshing;
}

export type RegisterResult = { id: string; email: string; verificationSent: boolean };

/** @param healthDataConsent obbligatorio (il backend rifiuta la registrazione senza) */
export async function register(
  email: string,
  password: string,
  healthDataConsent: boolean,
  aiConsent: boolean,
): Promise<RegisterResult> {
  const { data } = await api.post<RegisterResult>('/auth/register', { email, password, healthDataConsent, aiConsent });
  return data;
}

export async function login(email: string, password: string): Promise<Session> {
  const { data } = await api.post<LoginResponse>('/auth/login', { email, password });
  return toSession(data);
}

/** Chiude la sessione anche sul server (il cookie di rinnovo non vale più). */
export async function logoutRemote(): Promise<void> {
  try {
    await api.post('/auth/logout');
  } catch {
    // Server irraggiungibile: la sessione locale si chiude comunque.
  }
}

export async function requestPasswordReset(email: string): Promise<void> {
  await api.post('/auth/password/forgot', { email });
}

export async function resetPassword(token: string, password: string): Promise<void> {
  await api.post('/auth/password/reset', { token, password });
}

export async function verifyEmail(token: string): Promise<void> {
  await api.post('/auth/verify-email', { token });
}

const bearer = (token: string) => ({ headers: { Authorization: `Bearer ${token}` } });

export async function fetchMe(token: string): Promise<{ id: string; email: string; emailVerified: boolean }> {
  const { data } = await api.get('/users/me', bearer(token));
  return data;
}

export async function resendVerification(token: string): Promise<void> {
  await api.post('/users/me/verification', null, bearer(token));
}

/** Cambia password: le altre sessioni si chiudono, questa continua con la sessione restituita. */
export async function changePassword(token: string, currentPassword: string, newPassword: string): Promise<Session> {
  const { data } = await api.post<LoginResponse>('/users/me/password', { currentPassword, newPassword }, bearer(token));
  return toSession(data);
}

export function statusOf(err: unknown): number | undefined {
  return axios.isAxiosError(err) ? err.response?.status : undefined;
}

/** Codice d'errore del backend ({"error": ...}) e attesa suggerita. */
export function authErrorOf(err: unknown): { status?: number; code?: string; retryAfterSeconds?: number } {
  if (!axios.isAxiosError(err)) return {};
  const data = err.response?.data as { error?: string; retryAfterSeconds?: number } | undefined;
  return { status: err.response?.status, code: data?.error, retryAfterSeconds: data?.retryAfterSeconds };
}

/** "tra 12 minuti" / "tra un minuto". */
export function waitText(seconds?: number): string {
  const minutes = Math.max(1, Math.ceil((seconds ?? 60) / 60));
  return minutes === 1 ? 'tra un minuto' : `tra ${minutes} minuti`;
}
