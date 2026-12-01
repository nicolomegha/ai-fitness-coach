import { useEffect, useState } from 'react';
import { Copy, Share2, ShoppingCart, X } from 'lucide-react';
import { statusOf, type Session } from './auth';
import { fetchShoppingList, shoppingText, type ShoppingList } from './checkin';

const DAYS = ['Lun', 'Mar', 'Mer', 'Gio', 'Ven', 'Sab', 'Dom'];

type Props = { session: Session; planId: string; today: number; onClose: () => void; onUnauthorized: () => void };

/** Lista della spesa del menu: giorni a scelta, voci da spuntare (ricordate sul dispositivo), copia e condividi. */
export function ShoppingListPanel({ session, planId, today, onClose, onUnauthorized }: Props) {
  // Di default da oggi a domenica: la spesa si fa per i giorni che restano.
  const [days, setDays] = useState<number[]>(() => Array.from({ length: 8 - Math.max(1, today) }, (_, i) => Math.max(1, today) + i));
  const [list, setList] = useState<ShoppingList | null>(null);
  const [error, setError] = useState('');
  const [copied, setCopied] = useState(false);
  const storageKey = `formaai.shopping.${planId}`;
  const [checked, setChecked] = useState<Set<string>>(() => {
    try {
      return new Set(JSON.parse(localStorage.getItem(storageKey) ?? '[]') as string[]);
    } catch {
      return new Set();
    }
  });

  useEffect(() => {
    if (days.length === 0) {
      setList(null);
      return;
    }
    let cancelled = false;
    fetchShoppingList(session.token, days)
      .then(l => !cancelled && (setList(l), setError('')))
      .catch(err => {
        if (cancelled) return;
        if (statusOf(err) === 401) onUnauthorized();
        else setError('Non riesco a preparare la lista. Riprova tra poco.');
      });
    return () => {
      cancelled = true;
    };
  }, [session.token, days, onUnauthorized]);

  function toggleItem(name: string) {
    setChecked(prev => {
      const next = new Set(prev);
      if (next.has(name)) next.delete(name);
      else next.add(name);
      try {
        localStorage.setItem(storageKey, JSON.stringify([...next]));
      } catch {
        // Storage non disponibile: le spunte valgono solo finché il pannello è aperto.
      }
      return next;
    });
  }

  const toggleDay = (d: number) => setDays(ds => (ds.includes(d) ? ds.filter(x => x !== d) : [...ds, d].sort()));
  const text = list ? shoppingText(list, checked) : '';
  const canShare = typeof navigator.share === 'function';

  async function copy() {
    try {
      await navigator.clipboard.writeText(text);
      setCopied(true);
      setTimeout(() => setCopied(false), 2000);
    } catch {
      setError('Copia non riuscita: seleziona e copia il testo a mano.');
    }
  }

  return (
    <div className="shopping" role="dialog" aria-labelledby="shopping-title">
      <div className="shopping-head">
        <h4 id="shopping-title"><ShoppingCart size={16} aria-hidden="true" /> Lista della spesa</h4>
        <button type="button" className="icon-close" onClick={onClose} aria-label="Chiudi la lista della spesa">
          <X size={16} />
        </button>
      </div>

      <div className="weekday-picks" role="group" aria-label="Giorni del menu">
        {DAYS.map((label, i) => (
          <button key={label} type="button" aria-pressed={days.includes(i + 1)} onClick={() => toggleDay(i + 1)}>
            {label}
          </button>
        ))}
      </div>

      {error && <div role="alert" className="status error">{error}</div>}
      {days.length === 0 && <p className="muted">Scegli almeno un giorno.</p>}

      {list && days.length > 0 && (
        <>
          {list.groups.map(g => (
            <section key={g.category} className="shopping-group">
              <h5>{g.category}</h5>
              <ul>
                {g.items.map(i => (
                  <li key={i.name} className={checked.has(i.name) ? 'checked' : undefined}>
                    <label>
                      <input type="checkbox" checked={checked.has(i.name)} onChange={() => toggleItem(i.name)} />
                      <span className="shopping-name">{i.name}</span>
                      <span className="shopping-qty">{i.quantity}</span>
                    </label>
                  </li>
                ))}
              </ul>
            </section>
          ))}
          <div className="row-actions">
            <button type="button" className="secondary compact" onClick={() => void copy()}>
              <Copy size={15} /> {copied ? 'Copiata!' : 'Copia la lista'}
            </button>
            {canShare && (
              <button type="button" className="secondary compact" onClick={() => void navigator.share({ title: 'Lista della spesa', text }).catch(() => undefined)}>
                <Share2 size={15} /> Condividi
              </button>
            )}
            {checked.size > 0 && (
              <button type="button" className="link-button" onClick={() => {
                setChecked(new Set());
                try { localStorage.removeItem(storageKey); } catch { /* ignora */ }
              }}>
                Togli le spunte
              </button>
            )}
          </div>
          <p className="coach-disclaimer">Quantità arrotondate per eccesso; i cibi indicati cotti sono convertiti nel peso da comprare (es. riso crudo).</p>
        </>
      )}
    </div>
  );
}
