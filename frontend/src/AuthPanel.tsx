import React, { useState } from 'react';
import { ArrowRight, Eye, EyeOff } from 'lucide-react';
import { authErrorOf, login, register, requestPasswordReset, waitText, type Session } from './auth';
import { ConsentCheckbox } from './ConsentGate';
import { PrivacyLink } from './PrivacyPolicy';

type Mode = 'login' | 'register' | 'forgot';
type Status = { kind: 'info' | 'error'; text: string } | null;

type Props = {
  onLogin: (session: Session) => void;
  /** Messaggio da mostrare all'apertura, es. "sessione scaduta". */
  notice?: string;
};

export function AuthPanel({ onLogin, notice }: Props) {
  const [mode, setMode] = useState<Mode>('login');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [healthConsent, setHealthConsent] = useState(false);
  const [aiConsent, setAiConsent] = useState(false);
  const [busy, setBusy] = useState(false);
  const [status, setStatus] = useState<Status>(notice ? { kind: 'info', text: notice } : null);

  const isLogin = mode === 'login';
  const isForgot = mode === 'forgot';

  function switchMode(next: Mode) {
    if (next === mode) return;
    setMode(next);
    setPassword('');
    setStatus(null);
  }

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    setBusy(true);
    setStatus(null);
    try {
      if (isLogin) {
        onLogin(await login(email, password));
        return;
      }
      if (isForgot) {
        await requestPasswordReset(email);
        setStatus({
          kind: 'info',
          text: `Se ${email.trim()} corrisponde a un account, riceverai a breve un'email con il link per scegliere una nuova password. Il link vale 30 minuti.`,
        });
        return;
      }
      const result = await register(email, password, healthConsent, aiConsent);
      setMode('login');
      setPassword('');
      setStatus({
        kind: 'info',
        text: result.verificationSent
          ? 'Account creato. Ti abbiamo inviato un\'email per confermare l\'indirizzo: intanto puoi già accedere.'
          : 'Account creato. Ora accedi con le tue credenziali.',
      });
    } catch (err) {
      setStatus({ kind: 'error', text: errorMessage(mode, authErrorOf(err)) });
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className="form-panel">
      <div className="tabs" role="tablist" aria-label="Accesso o registrazione">
        <button type="button" role="tab" aria-selected={!isForgot && isLogin} onClick={() => switchMode('login')}>
          Accedi
        </button>
        <button type="button" role="tab" aria-selected={mode === 'register'} onClick={() => switchMode('register')}>
          Registrati
        </button>
      </div>

      <span className="eyebrow">{isLogin ? 'BENTORNATO' : isForgot ? 'RECUPERO PASSWORD' : 'INIZIA DA QUI'}</span>
      <h2>{isLogin ? 'Accedi al tuo account' : isForgot ? 'Password dimenticata' : 'Crea il tuo account'}</h2>
      <p>
        {isLogin
          ? 'Inserisci email e password per riprendere il tuo percorso.'
          : isForgot
            ? 'Scrivi l\'email del tuo account: ti invieremo un link per scegliere una nuova password.'
            : 'Bastano email e password: il profilo fitness lo completerai dopo.'}
      </p>

      <form onSubmit={handleSubmit}>
        <label htmlFor="email">Indirizzo email</label>
        <input
          id="email"
          type="email"
          autoComplete="email"
          value={email}
          onChange={e => setEmail(e.target.value)}
          placeholder="nome@email.it"
          required
        />

        {!isForgot && (
          <>
            <label htmlFor="password">Password</label>
            <div className="password-field">
              <input
                id="password"
                type={showPassword ? 'text' : 'password'}
                autoComplete={isLogin ? 'current-password' : 'new-password'}
                minLength={isLogin ? undefined : 12}
                value={password}
                onChange={e => setPassword(e.target.value)}
                placeholder={isLogin ? 'La tua password' : 'Almeno 12 caratteri'}
                required
              />
              <button
                type="button"
                className="icon-button"
                onClick={() => setShowPassword(v => !v)}
                aria-label={showPassword ? 'Nascondi password' : 'Mostra password'}
                aria-pressed={showPassword}
              >
                {showPassword ? <EyeOff size={18} /> : <Eye size={18} />}
              </button>
            </div>
          </>
        )}

        {isLogin && (
          <button type="button" className="link-button forgot-link" onClick={() => switchMode('forgot')}>
            Password dimenticata?
          </button>
        )}

        {mode === 'register' && (
          <fieldset className="consents">
            <legend>Privacy</legend>
            <ConsentCheckbox
              id="register-health"
              checked={healthConsent}
              onChange={setHealthConsent}
              label={<>Acconsento al trattamento dei miei dati relativi alla salute (obbligatorio)</>}
              hint={<>Peso, misure, alimentazione e allenamenti servono a calcolare obiettivi e piani. Leggi <PrivacyLink>l'informativa privacy</PrivacyLink>.</>}
            />
            <ConsentCheckbox
              id="register-ai"
              checked={aiConsent}
              onChange={setAiConsent}
              label="Attiva le funzioni AI (facoltativo)"
              hint="Chat, stima dei pasti, piani e menu generati inviano alcuni dati a Groq (USA). Puoi cambiare idea dal profilo."
            />
          </fieldset>
        )}

        <button type="submit" className="primary" disabled={busy || (mode === 'register' && !healthConsent)}>
          {busy
            ? isLogin ? 'Accesso...' : isForgot ? 'Invio...' : 'Creazione...'
            : isLogin ? 'Accedi' : isForgot ? 'Invia il link' : 'Crea account'}
          <ArrowRight size={18} />
        </button>

        {isForgot && (
          <button type="button" className="link-button forgot-link" onClick={() => switchMode('login')}>
            Torna all'accesso
          </button>
        )}

        {status && (
          <div role={status.kind === 'error' ? 'alert' : 'status'} className={`status ${status.kind}`}>
            {status.text}
          </div>
        )}
      </form>

      <div className="disclaimer">
        Prototipo in sviluppo. Non inserire informazioni sanitarie reali in questa versione. <PrivacyLink>Informativa privacy</PrivacyLink>
      </div>
    </section>
  );
}

function errorMessage(mode: Mode, { status, code, retryAfterSeconds }: ReturnType<typeof authErrorOf>): string {
  if (status === undefined) return 'Server non raggiungibile. Controlla che il backend sia avviato.';
  if (code === 'TOO_MANY_ATTEMPTS') {
    return mode === 'login'
      ? `Troppi tentativi non riusciti. Per sicurezza l'accesso è bloccato: riprova ${waitText(retryAfterSeconds)} o reimposta la password.`
      : `Troppe richieste ravvicinate. Riprova ${waitText(retryAfterSeconds)}.`;
  }
  if (mode === 'login') {
    if (status === 401) return 'Email o password non corretti.';
    if (status === 400) return 'Controlla di aver inserito email e password valide.';
    return 'Accesso non riuscito. Riprova tra poco.';
  }
  if (mode === 'forgot') {
    if (status === 400) return 'Inserisci un indirizzo email valido.';
    return 'Invio non riuscito. Riprova tra poco.';
  }
  if (code === 'REGISTRATION_CLOSED') return 'Le iscrizioni a questa app sono chiuse. Se hai già un account, accedi.';
  if (status === 409) return 'Questa email è già registrata. Prova ad accedere.';
  if (status === 400) return 'Dati non validi: usa una email corretta e una password di almeno 12 caratteri.';
  return 'Registrazione non riuscita. Riprova tra poco.';
}
