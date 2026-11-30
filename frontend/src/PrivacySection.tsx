import React, { useCallback, useEffect, useState } from 'react';
import { Download, ShieldCheck, Trash2 } from 'lucide-react';
import { statusOf, type Session } from './auth';
import { PrivacyLink } from './PrivacyPolicy';
import { CONSENTS_CHANGED, deleteAccount, downloadMyData, fetchConsents, isValid, setConsent, type ConsentStatus } from './privacy';

type Props = {
  session: Session;
  onUnauthorized: () => void;
  /** Il consenso ai dati sulla salute è stato revocato: l'app torna alla richiesta di consenso. */
  onHealthConsentRevoked: () => void;
  onDeleted: () => void;
};

const dateFormat = new Intl.DateTimeFormat('it-IT', { day: 'numeric', month: 'long', year: 'numeric' });

/** Sezione "Privacy e dati" del profilo: consensi, informativa, esportazione e cancellazione. */
export function PrivacySection({ session, onUnauthorized, onHealthConsentRevoked, onDeleted }: Props) {
  const [status, setStatus] = useState<ConsentStatus | null>(null);
  const [error, setError] = useState('');
  const [confirmRevoke, setConfirmRevoke] = useState(false);

  const load = useCallback(async () => {
    try {
      setStatus(await fetchConsents(session.token));
    } catch (err) {
      if (statusOf(err) === 401) onUnauthorized();
      else setError('Non riesco a caricare i consensi.');
    }
  }, [session.token, onUnauthorized]);

  useEffect(() => {
    void load();
    const reload = () => void load();
    window.addEventListener(CONSENTS_CHANGED, reload);
    return () => window.removeEventListener(CONSENTS_CHANGED, reload);
  }, [load]);

  async function toggleAi(granted: boolean) {
    setError('');
    try {
      setStatus(await setConsent(session.token, 'AI_PROCESSING', granted));
    } catch (err) {
      if (statusOf(err) === 401) onUnauthorized();
      else setError('Non sono riuscito a salvare la scelta. Riprova.');
    }
  }

  async function revokeHealth() {
    try {
      await setConsent(session.token, 'HEALTH_DATA', false);
      onHealthConsentRevoked();
    } catch (err) {
      if (statusOf(err) === 401) onUnauthorized();
      else setError('Non sono riuscito a revocare il consenso. Riprova.');
    }
  }

  const aiOn = status ? isValid(status.ai) : false;

  return (
    <section className="card privacy" aria-labelledby="privacy-title">
      <div className="card-head">
        <h3 id="privacy-title"><ShieldCheck size={17} aria-hidden="true" /> Privacy e dati</h3>
      </div>
      {status && (
        <>
          <p className="muted">
            Consenso ai dati sulla salute dato il {status.healthData.at ? dateFormat.format(new Date(status.healthData.at)) : '—'}{' '}
            (informativa del {status.currentVersion}). Leggi <PrivacyLink>l'informativa privacy</PrivacyLink>.
          </p>
          <div className="consent-check">
            <input
              id="profile-ai"
              type="checkbox"
              role="switch"
              checked={aiOn}
              onChange={e => void toggleAi(e.target.checked)}
              aria-describedby="profile-ai-hint"
            />
            <label htmlFor="profile-ai">
              <span className="consent-label">Funzioni AI</span>
              <small id="profile-ai-hint">
                {aiOn
                  ? 'Attive: chat, stima dei pasti, piani e menu generati inviano alcuni dati a Groq (USA).'
                  : 'Spente: nessun dato va a Groq; piani e menu sono calcolati da regole e la chat non è disponibile.'}
              </small>
            </label>
          </div>
        </>
      )}
      {error && <div role="alert" className="status error">{error}</div>}

      <DataActions session={session} onUnauthorized={onUnauthorized} onDeleted={onDeleted} />

      {confirmRevoke ? (
        <div className="danger-box" role="group" aria-label="Revoca del consenso">
          <p>Senza questo consenso non potrai usare l'app finché non lo darai di nuovo. I dati restano salvati finché non elimini l'account.</p>
          <div className="row-actions">
            <button type="button" className="secondary compact danger" onClick={() => void revokeHealth()}>Revoca</button>
            <button type="button" className="link-button" onClick={() => setConfirmRevoke(false)}>Annulla</button>
          </div>
        </div>
      ) : (
        <button type="button" className="link-button" onClick={() => setConfirmRevoke(true)}>
          Revoca il consenso ai dati sulla salute
        </button>
      )}
    </section>
  );
}

/** Scarica i miei dati / elimina l'account (con conferma della password). */
export function DataActions({ session, onUnauthorized, onDeleted }: { session: Session; onUnauthorized: () => void; onDeleted: () => void }) {
  const [downloading, setDownloading] = useState(false);
  const [deleting, setDeleting] = useState(false);
  const [password, setPassword] = useState('');
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState('');

  async function download() {
    setDownloading(true);
    setMessage('');
    try {
      await downloadMyData(session.token);
    } catch (err) {
      if (statusOf(err) === 401) onUnauthorized();
      else setMessage('Download non riuscito. Riprova tra poco.');
    } finally {
      setDownloading(false);
    }
  }

  async function remove(e: React.FormEvent) {
    e.preventDefault();
    setBusy(true);
    setMessage('');
    try {
      await deleteAccount(session.token, password);
      onDeleted();
    } catch (err) {
      const status = statusOf(err);
      if (status === 401) onUnauthorized();
      else setMessage(status === 403 ? 'Password non corretta.' : 'Eliminazione non riuscita. Riprova tra poco.');
      setBusy(false);
    }
  }

  return (
    <div className="data-actions">
      <button type="button" className="secondary compact" onClick={() => void download()} disabled={downloading}>
        <Download size={16} /> {downloading ? 'Preparo il file...' : 'Scarica i miei dati'}
      </button>
      {!deleting ? (
        <button type="button" className="secondary compact danger" onClick={() => setDeleting(true)}>
          <Trash2 size={16} /> Elimina account
        </button>
      ) : (
        <form className="danger-box" onSubmit={remove} aria-label="Eliminazione dell'account">
          <p>
            <strong>Operazione definitiva.</strong> Cancelleremo subito account, profilo, misure, diario, allenamenti,
            piani e consensi. Non si può annullare: se vuoi, prima scarica i tuoi dati.
          </p>
          <label htmlFor="delete-password">Conferma con la password</label>
          <input
            id="delete-password"
            type="password"
            autoComplete="current-password"
            value={password}
            onChange={e => setPassword(e.target.value)}
            required
          />
          <div className="row-actions">
            <button type="submit" className="secondary compact danger" disabled={busy || password.length === 0}>
              {busy ? 'Elimino...' : 'Elimina definitivamente'}
            </button>
            <button type="button" className="link-button" onClick={() => { setDeleting(false); setPassword(''); setMessage(''); }}>
              Annulla
            </button>
          </div>
        </form>
      )}
      {message && <div role="alert" className="status error">{message}</div>}
    </div>
  );
}
