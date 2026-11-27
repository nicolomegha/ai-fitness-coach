import axios from 'axios';
import { api } from './auth';

export type CoachAdvice = {
  summary: string;
  observations: string[];
  suggestions: { title: string; detail: string }[];
  /** Stringa vuota se non serve un'avvertenza. */
  caution: string;
};

export type CoachAdviceResponse = {
  id: string;
  createdAt: string;
  model: string;
  /** RULES = coach gratuito a regole; AI = Claude (attivo solo se il server ha una chiave API). */
  source: 'RULES' | 'AI';
  advice: CoachAdvice;
  /** Da quando si può chiedere un nuovo consiglio. */
  nextAvailableAt: string;
};

/** Codici d'errore del backend (campo "error" della risposta). */
export type CoachErrorCode = 'COACH_NOT_CONFIGURED' | 'PROFILE_REQUIRED' | 'COACH_COOLDOWN' | 'COACH_UNAVAILABLE';

function bearer(token: string) {
  return { headers: { Authorization: `Bearer ${token}` } };
}

/** Ultimo consiglio, oppure `null` se non ne è mai stato generato uno. */
export async function fetchLatestAdvice(token: string): Promise<CoachAdviceResponse | null> {
  try {
    const { data } = await api.get<CoachAdviceResponse>('/coach/advice/latest', bearer(token));
    return data;
  } catch (err) {
    if (axios.isAxiosError(err) && err.response?.status === 404) return null;
    throw err;
  }
}

export async function requestAdvice(token: string): Promise<CoachAdviceResponse> {
  // La generazione può richiedere decine di secondi.
  const { data } = await api.post<CoachAdviceResponse>('/coach/advice', null, { ...bearer(token), timeout: 120_000 });
  return data;
}

export function coachErrorOf(err: unknown): { code?: CoachErrorCode; retryAfterSeconds?: number } {
  if (!axios.isAxiosError(err)) return {};
  const data = err.response?.data as { error?: CoachErrorCode; retryAfterSeconds?: number } | undefined;
  return { code: data?.error, retryAfterSeconds: data?.retryAfterSeconds };
}
