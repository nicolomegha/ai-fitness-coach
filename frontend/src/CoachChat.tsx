import React, { useEffect, useRef, useState } from 'react';
import { MessageCircle, Send, Trash2, X } from 'lucide-react';
import type { Session } from './auth';
import { ChatText } from './ChatText';
import { MAX_MESSAGE_LENGTH, chatErrorOf, sendChat, type ChatMessage } from './chat';

type Props = {
  session: Session;
  onUnauthorized: () => void;
  /** Se presente mostra il pulsante di chiusura (chat nel pannello a comparsa). */
  onClose?: () => void;
  /** Il pannello è visibile: quando diventa true il cursore va nel campo di testo. */
  open?: boolean;
};

const SUGGESTIONS = [
  'Come sto andando rispetto al mio obiettivo?',
  'Cosa posso mangiare dopo l\'allenamento?',
  'Mi dai un allenamento per oggi?',
];

/** La conversazione resta solo in questa scheda del browser (il server non la salva). */
function storageKey(userId: string) {
  return `formaai.chat.${userId}`;
}

function loadConversation(userId: string): ChatMessage[] {
  try {
    const raw = sessionStorage.getItem(storageKey(userId));
    return raw ? (JSON.parse(raw) as ChatMessage[]) : [];
  } catch {
    return [];
  }
}

function minutesText(seconds: number) {
  if (seconds < 90) return `${Math.max(1, Math.round(seconds))} secondi`;
  const minutes = Math.round(seconds / 60);
  return minutes < 90 ? `${minutes} minuti` : `${Math.round(minutes / 60)} ore`;
}

export function CoachChat({ session, onUnauthorized, onClose, open = true }: Props) {
  const [messages, setMessages] = useState<ChatMessage[]>(() => loadConversation(session.id));
  const [draft, setDraft] = useState('');
  const [busy, setBusy] = useState(false);
  const [notice, setNotice] = useState<{ kind: 'info' | 'error'; text: string } | null>(null);
  const [remaining, setRemaining] = useState<number | null>(null);
  const logRef = useRef<HTMLDivElement>(null);
  const inputRef = useRef<HTMLTextAreaElement>(null);

  useEffect(() => {
    if (open && onClose) inputRef.current?.focus();
  }, [open, onClose]);

  useEffect(() => {
    try {
      sessionStorage.setItem(storageKey(session.id), JSON.stringify(messages));
    } catch {
      // Storage non disponibile: la conversazione resta solo in memoria.
    }
    // Mostra sempre l'ultimo messaggio.
    const log = logRef.current;
    if (log) log.scrollTop = log.scrollHeight;
  }, [messages, session.id]);

  async function send(text: string) {
    const content = text.trim();
    if (!content || busy) return;
    const conversation: ChatMessage[] = [...messages, { role: 'user', content }];
    setMessages(conversation);
    setDraft('');
    setBusy(true);
    setNotice(null);
    try {
      const { reply, remainingToday } = await sendChat(session.token, conversation);
      setMessages([...conversation, { role: 'assistant', content: reply }]);
      setRemaining(remainingToday);
    } catch (err) {
      const { status, code, retryAfterSeconds } = chatErrorOf(err);
      if (status === 401) {
        onUnauthorized();
        return;
      }
      // Il messaggio non ha avuto risposta: lo tolgo dalla conversazione e lo rimetto nel campo di testo.
      setMessages(messages);
      setDraft(content);
      setNotice(errorNotice(status, code, retryAfterSeconds));
    } finally {
      setBusy(false);
    }
  }

  function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    void send(draft);
  }

  function handleKeyDown(e: React.KeyboardEvent<HTMLTextAreaElement>) {
    // Invio manda il messaggio, Maiusc+Invio va a capo.
    if (e.key === 'Enter' && !e.shiftKey && !e.nativeEvent.isComposing) {
      e.preventDefault();
      void send(draft);
    }
  }

  function clear() {
    setMessages([]);
    setNotice(null);
  }

  return (
    <section className="card chat" aria-labelledby="chat-title">
      <div className="card-head">
        <h3 id="chat-title">
          <MessageCircle size={18} aria-hidden="true" /> Chiedi al coach
        </h3>
        <div className="chat-head-actions">
          {messages.length > 0 && (
            <button type="button" className="link-button" onClick={clear}>
              <Trash2 size={14} aria-hidden="true" /> Nuova chat
            </button>
          )}
          {onClose && (
            <button type="button" className="icon-close" onClick={onClose} aria-label="Chiudi la chat">
              <X size={18} />
            </button>
          )}
        </div>
      </div>

      <div className="chat-log" ref={logRef} role="log" aria-live="polite" aria-label="Conversazione con il coach">
        {messages.length === 0 && !busy && (
          <div className="chat-empty">
            <p>Fai una domanda su allenamento, alimentazione o abitudini: il coach conosce profilo, misure, pasti e allenamenti.</p>
            <div className="chat-suggestions">
              {SUGGESTIONS.map(s => (
                <button key={s} type="button" onClick={() => void send(s)}>
                  {s}
                </button>
              ))}
            </div>
          </div>
        )}
        {messages.map((m, i) => (
          <div key={i} className={`bubble ${m.role}`}>
            <span className="sr-only">{m.role === 'user' ? 'Tu:' : 'Coach:'}</span>
            {m.role === 'assistant' ? <ChatText text={m.content} /> : m.content}
          </div>
        ))}
        {busy && (
          <div className="bubble assistant typing" role="status">
            <span className="dot-pulse" aria-hidden="true" /> Il coach sta scrivendo…
          </div>
        )}
      </div>

      {notice && (
        <div role={notice.kind === 'error' ? 'alert' : 'status'} className={`status ${notice.kind}`}>
          {notice.text}
        </div>
      )}

      <form className="chat-form" onSubmit={handleSubmit}>
        <label htmlFor="chat-input" className="sr-only">
          Scrivi al coach
        </label>
        <textarea
          id="chat-input"
          ref={inputRef}
          rows={2}
          maxLength={MAX_MESSAGE_LENGTH}
          value={draft}
          onChange={e => setDraft(e.target.value)}
          onKeyDown={handleKeyDown}
          placeholder="Scrivi una domanda…"
          disabled={busy}
        />
        <button type="submit" className="send-button" disabled={busy || !draft.trim()} aria-label="Invia">
          <Send size={18} aria-hidden="true" />
        </button>
      </form>
      <p className="coach-disclaimer">
        Risposte generate dall'AI (Groq): possono contenere errori e non sostituiscono il parere di un medico.
        {remaining !== null && ` Messaggi rimasti oggi: ${remaining}.`}
      </p>
    </section>
  );
}

function errorNotice(status?: number, code?: string, retryAfterSeconds?: number): { kind: 'info' | 'error'; text: string } {
  switch (code) {
    case 'CHAT_NOT_CONFIGURED':
      return { kind: 'info', text: 'La chat non è ancora attiva su questo server (manca la chiave Groq). Intanto puoi usare il consiglio automatico qui sopra.' };
    case 'PROFILE_REQUIRED':
      return { kind: 'info', text: 'Completa il tuo profilo (icona in alto a destra): il coach ne ha bisogno per risponderti.' };
    case 'CHAT_DAILY_LIMIT':
      return { kind: 'info', text: `Hai usato tutti i messaggi di oggi. Potrai scrivere di nuovo tra ${minutesText(retryAfterSeconds ?? 3600)}.` };
    case 'CHAT_RATE_LIMITED':
      return { kind: 'info', text: `Il coach è molto richiesto in questo momento. Riprova tra ${minutesText(retryAfterSeconds ?? 60)}.` };
    default:
      return status === undefined
        ? { kind: 'error', text: 'Server non raggiungibile o risposta troppo lenta. Riprova tra poco.' }
        : { kind: 'error', text: 'Il coach non riesce a rispondere in questo momento. Riprova tra poco.' };
  }
}
