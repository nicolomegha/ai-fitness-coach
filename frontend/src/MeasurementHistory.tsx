import { useState } from 'react';
import { Trash2 } from 'lucide-react';
import { METRICS, formatFullDate, formatValue, type Measurement } from './measurements';

type Props = {
  measurements: Measurement[];
  onDelete: (id: string) => Promise<void>;
};

const PREVIEW = 8;

/** Storico in tabella: è anche la vista accessibile dei dati del grafico. */
export function MeasurementHistory({ measurements, onDelete }: Props) {
  const [expanded, setExpanded] = useState(false);
  const [confirming, setConfirming] = useState<string | null>(null);
  const [deleting, setDeleting] = useState<string | null>(null);
  const [error, setError] = useState('');

  const rows = expanded ? measurements : measurements.slice(0, PREVIEW);

  async function handleDelete(id: string) {
    if (confirming !== id) {
      setConfirming(id);
      return;
    }
    setDeleting(id);
    setError('');
    try {
      await onDelete(id);
    } catch {
      setError('Eliminazione non riuscita. Riprova.');
    } finally {
      setDeleting(null);
      setConfirming(null);
    }
  }

  return (
    <section className="card" aria-labelledby="history-title">
      <h3 id="history-title">Storico</h3>
      {measurements.length === 0 ? (
        <p className="card-sub">Nessuna misurazione ancora.</p>
      ) : (
        <>
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th scope="col">Data</th>
                  {METRICS.map(m => (
                    <th key={m.key} scope="col" className="num">
                      {m.label} <span className="unit">{m.unit}</span>
                    </th>
                  ))}
                  <th scope="col"><span className="sr-only">Azioni</span></th>
                </tr>
              </thead>
              <tbody>
                {rows.map(row => (
                  <tr key={row.id}>
                    <th scope="row">{formatFullDate(row.measuredAt)}</th>
                    {METRICS.map(m => (
                      <td key={m.key} className="num">
                        {row[m.key] !== null ? formatValue(row[m.key]!) : <span className="empty">—</span>}
                      </td>
                    ))}
                    <td className="actions">
                      <button
                        type="button"
                        className={'delete-button' + (confirming === row.id ? ' confirm' : '')}
                        onClick={() => void handleDelete(row.id)}
                        onBlur={() => setConfirming(c => (c === row.id ? null : c))}
                        disabled={deleting === row.id}
                        aria-label={
                          confirming === row.id
                            ? `Conferma eliminazione della misurazione del ${formatFullDate(row.measuredAt)}`
                            : `Elimina la misurazione del ${formatFullDate(row.measuredAt)}`
                        }
                      >
                        <Trash2 size={15} />
                        {confirming === row.id && <span>Conferma</span>}
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {error && <div role="alert" className="status error">{error}</div>}
          {measurements.length > PREVIEW && (
            <button type="button" className="link-button more" onClick={() => setExpanded(e => !e)}>
              {expanded ? 'Mostra meno' : `Mostra tutte (${measurements.length})`}
            </button>
          )}
        </>
      )}
    </section>
  );
}
