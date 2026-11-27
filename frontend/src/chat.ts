import axios from 'axios';
import { api } from './auth';

export type ChatMessage = { role: 'user' | 'assistant'; content: string };

export type ChatReply = { reply: string; remainingToday: number };

export type ChatErrorCode =
  | 'CHAT_NOT_CONFIGURED'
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
    { messages: messages.slice(-MAX_SENT) },
    { headers: { Authorization: `Bearer ${token}` }, timeout: 60_000 },
  );
  return data;
}

export function chatErrorOf(err: unknown): { status?: number; code?: ChatErrorCode; retryAfterSeconds?: number } {
  if (!axios.isAxiosError(err)) return {};
  const data = err.response?.data as { error?: ChatErrorCode; retryAfterSeconds?: number } | undefined;
  return { status: err.response?.status, code: data?.error, retryAfterSeconds: data?.retryAfterSeconds };
}
