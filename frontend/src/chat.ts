import axios from 'axios';
import { api } from './auth';

/** Modifica del menu proposta dal coach; si applica solo dopo la conferma dell'utente. */
export type MenuChange = {
  /** 1-7, oppure 0 = tutta la settimana. */
  day: number;
  /** BREAKFAST, LUNCH, DINNER, SNACK, oppure null = tutti i pasti. */
  meal: 'BREAKFAST' | 'LUNCH' | 'DINNER' | 'SNACK' | null;
  where: string;
  from: string;
  to: string;
  occurrences: number;
  grams: number;
};

export type MenuProposal = { reply: string; planId: string; changes: MenuChange[] };

/**
 * Messaggio della conversazione. Al server vanno solo ruolo e testo; la proposta (e se è stata applicata)
 * resta nella scheda del browser.
 */
export type ChatMessage = {
  role: 'user' | 'assistant';
  content: string;
  proposal?: MenuProposal;
  proposalState?: 'pending' | 'applied' | 'dismissed';
};

export type ChatReply = { reply: string; remainingToday: number; proposal?: MenuProposal | null };

export type ChatErrorCode =
  | 'CHAT_NOT_CONFIGURED'
  | 'AI_CONSENT_REQUIRED'
  | 'PROFILE_REQUIRED'
  | 'CHAT_DAILY_LIMIT'
  | 'CHAT_RATE_LIMITED'
  | 'CHAT_UNAVAILABLE'
  | 'INVALID_CONVERSATION';

/** Lunghezza massima di un messaggio (come nel backend). */
export const MAX_MESSAGE_LENGTH = 2000;
/** Messaggi inviati al server: il backend usa comunque solo i più recenti. */
const MAX_SENT = 40;

export async function sendChat(token: string, messages: ChatMessage[]): Promise<ChatReply> {
  const { data } = await api.post<ChatReply>(
    '/coach/chat',
    { messages: messages.slice(-MAX_SENT).map(m => ({ role: m.role, content: m.content })) },
    { headers: { Authorization: `Bearer ${token}` }, timeout: 60_000 },
  );
  return data;
}

export function chatErrorOf(err: unknown): { status?: number; code?: ChatErrorCode; retryAfterSeconds?: number } {
  if (!axios.isAxiosError(err)) return {};
  const data = err.response?.data as { error?: ChatErrorCode; retryAfterSeconds?: number } | undefined;
  return { status: err.response?.status, code: data?.error, retryAfterSeconds: data?.retryAfterSeconds };
}
