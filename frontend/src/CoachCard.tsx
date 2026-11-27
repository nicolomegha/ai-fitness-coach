import { useCallback, useEffect, useState } from 'react';
import { AlertTriangle, Lightbulb, Sparkles } from 'lucide-react';
import { statusOf, type Session } from './auth';
import { coachErrorOf, fetchLatestAdvice, requestAdvice, type CoachAdviceResponse } from './coach';

type Props = {
  session: Session;
  onUnauthorized: () => void;
};

type Notice = { kind: 'info' | 'error'; text: string } | null;

function timeOf(iso: string) {
  return new Date(iso).toLocaleTimeString('it-IT', { hour: '2-digit', minute: '2-digit' });
}

function dateTimeOf(iso: string) {
  return new Date(iso).toLocaleString('it-IT', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' });
}

export function CoachCard({ session, onUnauthorized }: Props) {
  const [latest, setLatest] = useState<CoachAdviceResponse | null | undefined>(undefined);
  const [busy, setBusy] = useState(false);
  const [notice, setNotice] = useState<Notice>(null);
  const [availableAt, setAvailableAt] = useState<number>(0);
  const [now, setNow] = useState(() => Date.now());

  useEffect(() => {
    let cancelled = false;
    fetchLatestAdvice(session.token)
      .then(advice => {
        if (cancelled) return;
        setLatest(advice);
        if (advice) setAvailableAt(new Date(advice.nextAvailableAt).getTime());
      })
      .catch(err => {
        if (cancelled) return;
        if (statusOf(err) === 401) onUnauthorized();
        else setLatest(null);
      });
    return () => {
      cancelled = true;
    };
  }, [session.token, onUnauthorized]);

  // Aggiorna lo stato del pulsante quando l'intervallo minimo scade.
  useEffect(() => {
    if (availableAt <= now) return;
    const timer = setTimeout(() => setNow(Date.now()), Math.min(availableAt - now + 250, 60_000));
    return () => clearTimeout(timer);
  }, [availableAt, now]);

  const ask = useCallback(async () => {
    setBusy(true);
    setNotice(null);
    try {
      const advice = await requestAdvice(session.token);
      setLatest(advice);
      setAvailableAt(new Date(advice.nextAvailableAt).getTime());
      setNow(Date.now());
    } catch (err) {
      if (statusOf(err) === 401) {
        onUnauthorized();
        return;
      }
      const { code, retryAfterSeconds } = coachErrorOf(err);
      if (code === 'COACH_COOLDOWN' && retryAfterSeconds) {
        setAvailableAt(Date.now() + retryAfterSeconds * 1000);
        setNow(Date.now());
      } else if (code === 'COACH_NOT_CONFIGURED') {
        setNotice({ kind: 'info', text: 'Il coach AI non è ancora attivo su questo server: manca la chiave API di Anthropic.' });
      } else if (code === 'PROFILE_REQUIRED') {
        setNotice({ kind: 'info', text: 'Completa il profilo qui a fianco per ricevere un consiglio.' });
      } else if (statusOf(err) === undefined) {
        setNotice({ kind: 'error', text: 'Server non raggiungibile o risposta troppo lenta. Riprova tra poco.' });
      } else {
        setNotice({ kind: 'error', text: 'Il coach non è disponibile in questo momento. Riprova tra poco.' });
      }
    } finally {
      setBusy(false);
    }
  }, [session.token, onUnauthorized]);

  const waiting = availableAt > now;
  const advice = latest?.advice;

  return (
    <section className="card coach" aria-labelledby="coach-title" aria-busy={busy}>
      <div className="card-head">
        <h3 id="coach-title">
          <Sparkles size={18} aria-hidden="true" /> Il tuo coach
        </h3>
        {latest && (
          <span className="card-sub">
            <span className={`coach-badge ${latest.source === 'AI' ? 'ai' : ''}`}>
              {latest.source === 'AI' ? 'AI · Claude' : 'Automatico'}
            </span>{' '}
            {dateTimeOf(latest.createdAt)}
          </span>
        )}
      </div>

      {busy ? (
        <div className="coach-thinking" role="status">
          <span className="dot-pulse" aria-hidden="true" />
          Il coach sta analizzando profilo e misurazioni…
        </div>
      ) : advice ? (
        <div className="coach-body">
          <p className="coach-summary">{advice.summary}</p>
          {advice.observations.length > 0 && (
            <>
              <h4>Cosa vedo nei tuoi dati</h4>
              <ul className="coach-observations">
                {advice.observations.map((o, i) => (
                  <li key={i}>{o}</li>
                ))}
              </ul>
            </>
          )}
          {advice.suggestions.length > 0 && (
            <>
              <h4>Per le prossime settimane</h4>
              <ul className="coach-suggestions">
                {advice.suggestions.map((s, i) => (
                  <li key={i}>
                    <Lightbulb size={16} aria-hidden="true" />
                    <div>
                      <strong>{s.title}</strong>
                      <span>{s.detail}</span>
                    </div>
                  </li>
                ))}
              </ul>
            </>
          )}
          {advice.caution.trim() && (
            <div className="coach-caution" role="note">
              <AlertTriangle size={16} aria-hidden="true" />
              <div>
                <strong>Attenzione</strong>
                <span>{advice.caution}</span>
              </div>
            </div>
          )}
        </div>
      ) : latest === null ? (
        <p className="card-sub coach-intro">
          Il coach legge profilo e misurazioni degli ultimi 90 giorni e ti suggerisce su cosa concentrarti.
        </p>
      ) : (
        <p className="card-sub coach-intro">Carico…</p>
      )}

      {notice && (
        <div role={notice.kind === 'error' ? 'alert' : 'status'} className={`status ${notice.kind}`}>
          {notice.text}
        </div>
      )}

      <div className="coach-actions">
        <button type="button" className="secondary compact" onClick={() => void ask()} disabled={busy || waiting}>
          <Sparkles size={16} aria-hidden="true" /> {advice ? 'Nuovo consiglio' : 'Chiedi un consiglio'}
        </button>
        {waiting && !busy && <span className="card-sub">disponibile dalle {timeOf(new Date(availableAt).toISOString())}</span>}
      </div>
      <p className="coach-disclaimer">
        {latest?.source === 'AI'
          ? "Consigli generati dall'AI: non sostituiscono il parere di un medico."
          : 'Consigli automatici basati sui tuoi dati: non sostituiscono il parere di un medico.'}
      </p>
    </section>
  );
}
