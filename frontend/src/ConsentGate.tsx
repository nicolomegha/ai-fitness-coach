import React, { useState } from 'react';
import { LogOut, ShieldCheck, Sparkles } from 'lucide-react';
import { statusOf, type Session } from './auth';
import { DataActions } from './PrivacySection';
import { PrivacyLink } from './PrivacyPolicy';
import { setConsent, type ConsentStatus } from './privacy';

type Props = {
  session: Session;
  status: ConsentStatus;
  onAccepted: () => void;
  onLogout: (reason?: string) => void;
  onUnauthorized: () => void;
};

/**
 * Richiesta del consenso ai dati sulla salute: compare a chi non l'ha mai dato (account creati prima), a chi l'ha
 * revocato e quando cambia l'informativa. Senza consenso non si accede ai dati, ma si può scaricarli o eliminarli.
 */
export function ConsentGate({ session, status, onAccepted, onLogout, onUnauthorized }: Props) {
  const changed = status.healthData.granted && !status.healthData.upToDate;
  const [health, setHealth] = useState(false);
  const [ai, setAi] = useState(status.ai.granted);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    if (!health) return;
    setBusy(true);
    setError('');
    try {
      await setConsent(session.token, 'HEALTH_DATA', true);
      // Si registra la scelta sulle funzioni AI anche se negativa: vale per la nuova informativa.
      await setConsent(session.token, 'AI_PROCESSING', ai);
      onAccepted();
    } catch (err) {
      if (statusOf(err) === 401) onUnauthorized();
      else setError('Non sono riuscito a salvare la scelta. Riprova tra poco.');
      setBusy(false);
    }
  }

  return (
    <main className="consent-gate">
      <section className="card consent-card" aria-labelledby="consent-title">
        <span className="eyebrow">Privacy</span>
        <h2 id="consent-title">{changed ? 'L\'informativa privacy è cambiata' : 'Prima di continuare'}</h2>
        <p>
          {changed
            ? 'Abbiamo aggiornato l\'informativa: per continuare a usare FormaAI conferma i tuoi consensi.'
            : 'FormaAI usa dati sulla tua salute (peso, misure, alimentazione, allenamenti) per calcolare obiettivi e piani. Ci serve il tuo consenso esplicito.'}{' '}
          Leggi <PrivacyLink>l'informativa privacy</PrivacyLink>.
        </p>

        <form onSubmit={submit} className="consent-form">
          <ConsentCheckbox
            id="gate-health"
            checked={health}
            onChange={setHealth}
            icon={<ShieldCheck size={18} aria-hidden="true" />}
            label="Acconsento al trattamento dei miei dati relativi alla salute"
            hint="Obbligatorio per usare l'app. Puoi revocarlo dal profilo."
          />
          <ConsentCheckbox
            id="gate-ai"
            checked={ai}
            onChange={setAi}
            icon={<Sparkles size={18} aria-hidden="true" />}
            label="Attiva le funzioni AI (facoltativo)"
            hint="Chat con il coach, stima dei pasti, piani e menu generati: alcuni dati vengono inviati a Groq (USA). Senza, piani e menu sono calcolati da regole."
          />
          <button type="submit" className="primary" disabled={!health || busy}>
            {busy ? 'Salvataggio...' : 'Continua'}
          </button>
          {error && <div role="alert" className="status error">{error}</div>}
        </form>

        <details className="consent-more">
          <summary>Non vuoi dare il consenso?</summary>
          <p className="muted">
            Senza consenso non possiamo mostrarti né usare i tuoi dati. Puoi comunque scaricarli o eliminare l'account.
          </p>
          <DataActions session={session} onUnauthorized={onUnauthorized} onDeleted={() => onLogout('Account e dati eliminati.')} />
        </details>

        <button type="button" className="secondary compact" onClick={() => onLogout()}>
          <LogOut size={16} /> Esci
        </button>
      </section>
    </main>
  );
}

export function ConsentCheckbox({
  id,
  checked,
  onChange,
  label,
  hint,
  icon,
}: {
  id: string;
  checked: boolean;
  onChange: (v: boolean) => void;
  label: React.ReactNode;
  hint?: React.ReactNode;
  icon?: React.ReactNode;
}) {
  return (
    <div className="consent-check">
      <input id={id} type="checkbox" checked={checked} onChange={e => onChange(e.target.checked)} aria-describedby={hint ? `${id}-hint` : undefined} />
      <label htmlFor={id}>
        <span className="consent-label">{icon} {label}</span>
        {hint && <small id={`${id}-hint`}>{hint}</small>}
      </label>
    </div>
  );
}
