import { useState } from 'react';
import { Sparkles } from 'lucide-react';
import { statusOf, type Session } from './auth';
import { PrivacyLink } from './PrivacyPolicy';
import { setConsent } from './privacy';

type Props = {
  session: Session;
  /** Cosa serve l'AI in questo punto, es. "la chat con il coach". */
  feature: string;
  onGranted: () => void;
  onUnauthorized: () => void;
};

/** Mostrato quando una funzione AI è richiesta senza consenso: spiega cosa viene inviato e permette di attivarla. */
export function AiConsentPrompt({ session, feature, onGranted, onUnauthorized }: Props) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  async function grant() {
    setBusy(true);
    setError('');
    try {
      await setConsent(session.token, 'AI_PROCESSING', true);
      onGranted();
    } catch (err) {
      if (statusOf(err) === 401) onUnauthorized();
      else setError('Non sono riuscito a salvare la scelta. Riprova.');
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="ai-consent" role="group" aria-label="Consenso alle funzioni AI">
      <p>
        <Sparkles size={15} aria-hidden="true" /> Per {feature} serve il tuo consenso alle funzioni AI: il testo che scrivi e
        un riepilogo dei tuoi dati vengono inviati a Groq (USA). Leggi <PrivacyLink>l'informativa privacy</PrivacyLink>. Puoi revocarlo dal profilo.
      </p>
      <button type="button" className="tile-action proposal-apply" onClick={() => void grant()} disabled={busy}>
        {busy ? 'Attivo...' : 'Attiva le funzioni AI'}
      </button>
      {error && <div role="alert" className="status error">{error}</div>}
    </div>
  );
}
