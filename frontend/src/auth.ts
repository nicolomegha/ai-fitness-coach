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

export type CurrentUser = {
  id: string;
  email: string;
};

const STORAGE_KEY = 'formaai.session';
const FALLBACK_TTL_MS = 60 * 60 * 1000;

export const api = axios.create({ baseURL: '/api/v1' });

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

export async function register(email: string, password: string) {
  await api.post('/auth/register', { email, password });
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

export async function fetchCurrentUser(token: string): Promise<CurrentUser> {
  const { data } = await api.get<CurrentUser>('/users/me', {
    headers: { Authorization: `Bearer ${token}` },
  });
  return data;
}

export function statusOf(err: unknown): number | undefined {
  return axios.isAxiosError(err) ? err.response?.status : undefined;
}
