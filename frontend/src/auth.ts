import axios from 'axios';

/** Sessione dell'utente autenticato, salvata solo per la scheda corrente. */
export type Session = {
  id: string;
  email: string;
  token: string;
  /** Scadenza del token in millisecondi (epoch). */
  expiresAt: number;
};

type LoginResponse = {
  id: string;
  email: string;
  accessToken: string;
  tokenType: string;
};

const STORAGE_KEY = 'formaai.session';
const FALLBACK_TTL_MS = 60 * 60 * 1000;

export const api = axios.create({ baseURL: '/api/v1' });

/** Evento globale: il backend ha rifiutato una richiesta per mancanza del consenso ai dati sulla salute. */
export const CONSENT_REQUIRED = 'formaai:consent-required';

api.interceptors.response.use(undefined, err => {
  if (axios.isAxiosError(err) && err.response?.status === 403
      && (err.response.data as { error?: string } | undefined)?.error === 'CONSENT_REQUIRED') {
    window.dispatchEvent(new Event(CONSENT_REQUIRED));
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

// sessionStorage: il token sparisce alla chiusura della scheda e non è condiviso tra schede.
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

/** @param healthDataConsent obbligatorio (il backend rifiuta la registrazione senza) */
export async function register(email: string, password: string, healthDataConsent: boolean, aiConsent: boolean) {
  await api.post('/auth/register', { email, password, healthDataConsent, aiConsent });
}

export async function login(email: string, password: string): Promise<Session> {
  const { data } = await api.post<LoginResponse>('/auth/login', { email, password });
  return {
    id: data.id,
    email: data.email,
    token: data.accessToken,
    expiresAt: readExpiry(data.accessToken) ?? Date.now() + FALLBACK_TTL_MS,
  };
}

export function statusOf(err: unknown): number | undefined {
  return axios.isAxiosError(err) ? err.response?.status : undefined;
}
