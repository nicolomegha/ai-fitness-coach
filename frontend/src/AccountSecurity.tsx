import React, { useState } from 'react';
import { Eye, EyeOff, KeyRound, MailCheck, X } from 'lucide-react';
import { authErrorOf, changePassword, resendVerification, resetPassword, waitText, type Session } from './auth';

/** Nuova password dal link ricevuto per email. */
export function ResetPasswordPanel({ token, onDone, onCancel }: { token: string; onDone: () => void; onCancel: () => void }) {
  const [password, setPassword] = useState('');
  const [confirm, setConfirm] = useState('');
  const [show, setShow] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    if (password !== confirm) {
      setError('Le due password non coincidono.');
      return;
    }
    setBusy(true);
    setError('');
    try {
      await resetPassword(token, password);
      onDone();
    } catch (err) {
      const { status, code } = authErrorOf(err);
      setError(
        code === 'INVALID_TOKEN'
          ? 'Il link non è valido o è scaduto (vale 30 minuti e una volta sola). Chiedine uno nuovo da "Password dimenticata?".'
          : status === 400
            ? 'La password deve avere almeno 12 caratteri.'
            : 'Non sono riuscito a salvare la password. Riprova tra poco.',
      );
      setBusy(false);
    }
  }

  return (
    <section className="form-panel">
      <span className="eyebrow">Recupero password</span>
      <h2>Scegli una nuova password</h2>
      <p>Dopo il salvataggio chiuderemo le sessioni aperte su tutti i dispositivi.</p>
      <form onSubmit={submit}>
        <label htmlFor="reset-password">Nuova password</label>
        <div className="password-field">
          <input
            id="reset-password"
            type={show ? 'text' : 'password'}
            autoComplete="new-password"
            minLength={12}
            value={password}
            onChange={e => setPassword(e.target.value)}
            placeholder="Almeno 12 caratteri"
            required
          />
          <button type="button" className="icon-button" onClick={() => setShow(v => !v)}
            aria-label={show ? 'Nascondi password' : 'Mostra password'} aria-pressed={show}>
            {show ? <EyeOff size={18} /> : <Eye size={18} />}
          </button>
        </div>
        <label htmlFor="reset-confirm">Ripeti la password</label>
        <input
          id="reset-confirm"
          type={show ? 'text' : 'password'}
          autoComplete="new-password"
          value={confirm}
          onChange={e => setConfirm(e.target.value)}
          required
        />
        <button type="submit" className="primary" disabled={busy}>
          {busy ? 'Salvataggio...' : 'Salva la nuova password'}
        </button>
        <button type="button" className="link-button forgot-link" onClick={onCancel}>
          Torna all'accesso
        </button>
        {error && <div role="alert" className="status error">{error}</div>}
      </form>
    </section>
  );
}

/** Avviso finché l'email non è confermata, con "Invia di nuovo". */
export function VerifyEmailBanner({ session, onUnauthorized }: { session: Session; onUnauthorized: () => void }) {
  const [state, setState] = useState<'idle' | 'sending' | 'sent' | 'error'>('idle');
  const [message, setMessage] = useState('');
  const [hidden, setHidden] = useState(false);
  if (hidden) return null;

  async function resend() {
    setState('sending');
    try {
      await resendVerification(session.token);
      setState('sent');
    } catch (err) {
      const { status, code, retryAfterSeconds } = authErrorOf(err);
      if (status === 401) return onUnauthorized();
      setState('error');
      setMessage(
        code === 'TOO_MANY_ATTEMPTS'
          ? `Hai già chiesto diverse email: riprova ${waitText(retryAfterSeconds)}.`
          : 'Invio non riuscito. Riprova più tardi.',
      );
    }
  }

  return (
    <div className="verify-banner" role="region" aria-label="Conferma dell'email">
      <MailCheck size={18} aria-hidden="true" />
      <p>
        {state === 'sent'
          ? <>Email inviata a <strong>{session.email}</strong>: apri il link per confermare l'indirizzo.</>
          : <>Conferma il tuo indirizzo email: ti serve per recuperare la password. Controlla la posta di <strong>{session.email}</strong>.</>}
        {state === 'error' && <span className="verify-error"> {message}</span>}
      </p>
      {state !== 'sent' && (
        <button type="button" className="link-button" onClick={() => void resend()} disabled={state === 'sending'}>
          {state === 'sending' ? 'Invio...' : 'Invia di nuovo'}
        </button>
      )}
      <button type="button" className="link-button" onClick={() => setHidden(true)} aria-label="Nascondi l'avviso">
        <X size={16} />
      </button>
    </div>
  );
}

/** Cambio password dal profilo: serve quella attuale. */
export function ChangePasswordForm({
  session,
  onChanged,
  onUnauthorized,
}: {
  session: Session;
  onChanged: (next: Session) => void;
  onUnauthorized: () => void;
}) {
  const [open, setOpen] = useState(false);
  const [current, setCurrent] = useState('');
  const [next, setNext] = useState('');
  const [busy, setBusy] = useState(false);
  const [status, setStatus] = useState<{ kind: 'info' | 'error'; text: string } | null>(null);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    setBusy(true);
    setStatus(null);
    try {
      const updated = await changePassword(session.token, current, next);
      onChanged(updated);
      setOpen(false);
      setCurrent('');
      setNext('');
      setStatus({ kind: 'info', text: 'Password aggiornata. Le sessioni sugli altri dispositivi sono state chiuse.' });
    } catch (err) {
      const { status: code, code: error, retryAfterSeconds } = authErrorOf(err);
      if (code === 401) return onUnauthorized();
      setStatus({
        kind: 'error',
        text: error === 'WRONG_PASSWORD'
          ? 'La password attuale non è corretta.'
          : error === 'TOO_MANY_ATTEMPTS'
            ? `Troppi tentativi: riprova ${waitText(retryAfterSeconds)}.`
            : code === 400
              ? 'La nuova password deve avere almeno 12 caratteri.'
              : 'Non sono riuscito a cambiare la password. Riprova tra poco.',
      });
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="change-password">
      {!open ? (
        <button type="button" className="secondary compact" onClick={() => { setOpen(true); setStatus(null); }}>
          <KeyRound size={16} /> Cambia password
        </button>
      ) : (
        <form onSubmit={submit} aria-label="Cambio password">
          <label htmlFor="current-password">Password attuale</label>
          <input id="current-password" type="password" autoComplete="current-password" value={current}
            onChange={e => setCurrent(e.target.value)} required />
          <label htmlFor="new-password">Nuova password</label>
          <input id="new-password" type="password" autoComplete="new-password" minLength={12} value={next}
            onChange={e => setNext(e.target.value)} placeholder="Almeno 12 caratteri" required />
          <div className="row-actions">
            <button type="submit" className="secondary compact" disabled={busy}>
              {busy ? 'Salvataggio...' : 'Salva'}
            </button>
            <button type="button" className="link-button" onClick={() => { setOpen(false); setStatus(null); }}>
              Annulla
            </button>
          </div>
        </form>
      )}
      {status && (
        <div role={status.kind === 'error' ? 'alert' : 'status'} className={`status ${status.kind}`}>{status.text}</div>
      )}
    </div>
  );
}
