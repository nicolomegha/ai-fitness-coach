import React, { useEffect, useRef, useState } from 'react';
import { ArrowRight, Check, MessageCircle, Send, Trash2, X } from 'lucide-react';
import { statusOf, type Session } from './auth';
import { ChatText } from './ChatText';
import { MAX_MESSAGE_LENGTH, chatErrorOf, sendChat, type ChatMessage, type MenuProposal } from './chat';
import { MEAL_PLAN_CHANGED, swapFood } from './mealPlan';
import { AiConsentPrompt } from './AiConsentPrompt';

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
  const [needsAiConsent, setNeedsAiConsent] = useState(false);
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
  }, [messages, session.id]);

  // Mostra sempre l'ultimo messaggio, anche mentre il coach scrive e quando si riapre il pannello.
  useEffect(() => {
    const log = logRef.current;
    if (log) log.scrollTop = log.scrollHeight;
  }, [messages, busy, open]);

  // Il campo cresce con il testo (fino a circa 5 righe), poi scorre.
  useEffect(() => {
    const el = inputRef.current;
    if (!el) return;
    el.style.height = 'auto';
    el.style.height = `${Math.min(el.scrollHeight, 140)}px`;
  }, [draft]);

  async function send(text: string) {
    const content = text.trim();
    if (!content || busy) return;
    const conversation: ChatMessage[] = [...messages, { role: 'user', content }];
    setMessages(conversation);
    setDraft('');
    setBusy(true);
    setNotice(null);
    try {
      const { reply, remainingToday, proposal } = await sendChat(session.token, conversation);
      setMessages([
        ...conversation,
        proposal ? { role: 'assistant', content: reply, proposal, proposalState: 'pending' } : { role: 'assistant', content: reply },
      ]);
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
      if (code === 'AI_CONSENT_REQUIRED') setNeedsAiConsent(true);
      else setNotice(errorNotice(status, code, retryAfterSeconds));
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

  function setProposalState(index: number, proposalState: ChatMessage['proposalState']) {
    setMessages(list => list.map((m, i) => (i === index ? { ...m, proposalState } : m)));
  }

  /** Applica al menu le sostituzioni proposte dal coach, una dopo l'altra. */
  async function applyProposal(index: number) {
    const proposal = messages[index]?.proposal;
    if (!proposal) return;
    setNotice(null);
    let applied = 0;
    for (const c of proposal.changes) {
      try {
        await swapFood(session.token, proposal.planId, c.from, c.to, c.day, c.meal);
        applied++;
      } catch (err) {
        if (statusOf(err) === 401) {
          onUnauthorized();
          return;
        }
        // Una sostituzione non più valida (es. già fatta) non blocca le altre.
      }
    }
    if (applied > 0) {
      setProposalState(index, 'applied');
      window.dispatchEvent(new Event(MEAL_PLAN_CHANGED));
    }
    if (applied < proposal.changes.length) {
      setNotice({
        kind: 'error',
        text:
          applied === 0
            ? 'Non sono riuscito ad applicare le modifiche: il menu potrebbe essere cambiato. Rigenera la proposta.'
            : `Applicate ${applied} modifiche su ${proposal.changes.length}: le altre non erano più valide.`,
      });
    }
  }

  return (
    <section className="card chat" aria-labelledby="chat-title">
      <div className="card-head">
        <h3 id="chat-title">
          <span className="chat-avatar" aria-hidden="true"><MessageCircle size={16} /></span> Chiedi al coach
        </h3>
        <div className="chat-head-actions">
          {messages.length > 0 && (
            <button type="button" className="link-button" onClick={clear}>
              <Trash2 size={14} aria-hidden="true" /> <span className="chat-new-label">Nuova chat</span>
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
            {m.proposal && (
              <ProposalCard
                proposal={m.proposal}
                state={m.proposalState ?? 'pending'}
                onApply={() => applyProposal(i)}
                onDismiss={() => setProposalState(i, 'dismissed')}
              />
            )}
          </div>
        ))}
        {busy && (
          <div className="bubble assistant typing" role="status">
            <span className="typing-dots" aria-hidden="true"><i /><i /><i /></span>
            <span className="sr-only">Il coach sta scrivendo…</span>
          </div>
        )}
      </div>

      {needsAiConsent && (
        <AiConsentPrompt
          session={session}
          feature="la chat con il coach"
          onUnauthorized={onUnauthorized}
          onGranted={() => {
            setNeedsAiConsent(false);
            void send(draft);
          }}
        />
      )}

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
          rows={1}
          enterKeyHint="send"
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

/** Modifica del menu proposta dal coach: si applica solo con la conferma dell'utente. */
function ProposalCard({
  proposal,
  state,
  onApply,
  onDismiss,
}: {
  proposal: MenuProposal;
  state: 'pending' | 'applied' | 'dismissed';
  onApply: () => Promise<void>;
  onDismiss: () => void;
}) {
  const [busy, setBusy] = useState(false);
  return (
    <div className="proposal" role="group" aria-label="Modifica proposta al menu">
      <ul>
        {proposal.changes.map(c => (
          <li key={`${c.day}-${c.meal}-${c.from}`}>
            <span className="proposal-where">{c.where}</span>
            <span>
              {c.from} <ArrowRight size={12} aria-label="sostituito da" /> <strong>{c.to}</strong> ({Math.round(c.grams)} g)
              {c.occurrences > 1 && <span className="muted-note"> · {c.occurrences} volte</span>}
            </span>
          </li>
        ))}
      </ul>
      {state === 'pending' ? (
        <div className="proposal-actions">
          <button
            type="button"
            className="tile-action proposal-apply"
            disabled={busy}
            onClick={async () => {
              setBusy(true);
              await onApply();
              setBusy(false);
            }}
          >
            <Check size={14} /> {busy ? 'Applico…' : 'Applica al menu'}
          </button>
          <button type="button" className="link-button" onClick={onDismiss} disabled={busy}>
            No, grazie
          </button>
        </div>
      ) : (
        <p className="muted-note">{state === 'applied' ? 'Modifiche applicate al menu settimanale.' : 'Proposta ignorata.'}</p>
      )}
    </div>
  );
}
