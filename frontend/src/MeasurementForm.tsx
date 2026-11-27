import React, { useState } from 'react';
import { Plus } from 'lucide-react';
import { statusOf } from './auth';
import { METRICS, type MeasurementInput, type MetricKey } from './measurements';
import { yearsAgoIso } from './profile';

type Props = {
  onSubmit: (input: MeasurementInput) => Promise<void>;
};

const EMPTY: Record<MetricKey, string> = { weightKg: '', waistCm: '', hipCm: '', chestCm: '' };

export function MeasurementForm({ onSubmit }: Props) {
  const today = yearsAgoIso(0);
  const [date, setDate] = useState(today);
  const [values, setValues] = useState(EMPTY);
  const [busy, setBusy] = useState(false);
  const [status, setStatus] = useState<{ kind: 'info' | 'error'; text: string } | null>(null);

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    const input: MeasurementInput = {};
    for (const m of METRICS) {
      const raw = values[m.key].trim().replace(',', '.');
      if (raw) input[m.key] = Number(raw);
    }
    if (Object.keys(input).length === 0) {
      setStatus({ kind: 'error', text: 'Inserisci almeno un valore.' });
      return;
    }
    // Oggi: il server usa l'ora attuale. Giorni passati: mezzogiorno locale, così la data non slitta col fuso.
    if (date !== today) input.measuredAt = new Date(`${date}T12:00:00`).toISOString();

    setBusy(true);
    setStatus(null);
    try {
      await onSubmit(input);
      setValues(EMPTY);
      setDate(today);
      setStatus({ kind: 'info', text: 'Misurazione salvata.' });
    } catch (err) {
      const code = statusOf(err);
      if (code === 401) return;
      setStatus({
        kind: 'error',
        text:
          code === 400
            ? 'Alcuni valori non sono validi. Controlla i campi.'
            : code === undefined
              ? 'Server non raggiungibile.'
              : 'Salvataggio non riuscito. Riprova.',
      });
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className="card" aria-labelledby="new-measurement-title">
      <h3 id="new-measurement-title">Nuova misurazione</h3>
      <p className="card-sub">Compila solo quello che hai misurato.</p>
      <form onSubmit={handleSubmit}>
        <label htmlFor="m-date">Data</label>
        <input id="m-date" type="date" max={today} min={yearsAgoIso(5)} value={date} onChange={e => setDate(e.target.value)} required />
        <div className="metric-grid">
          {METRICS.map(m => (
            <div key={m.key}>
              <label htmlFor={`m-${m.key}`}>
                {m.label} ({m.unit})
              </label>
              <input
                id={`m-${m.key}`}
                type="number"
                inputMode="decimal"
                min={m.min}
                max={m.max}
                step={0.1}
                value={values[m.key]}
                onChange={e => setValues(v => ({ ...v, [m.key]: e.target.value }))}
              />
            </div>
          ))}
        </div>
        <button type="submit" className="primary" disabled={busy}>
          <Plus size={18} /> {busy ? 'Salvataggio...' : 'Aggiungi'}
        </button>
        {status && (
          <div role={status.kind === 'error' ? 'alert' : 'status'} className={`status ${status.kind}`}>
            {status.text}
          </div>
        )}
      </form>
    </section>
  );
}
