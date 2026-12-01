import { useEffect, useState } from 'react';
import { ClipboardCheck, Lightbulb, RefreshCw, Sparkle } from 'lucide-react';
import { statusOf, type Session } from './auth';
import { fetchLatestCheckIn, markCheckInSeen, type CheckIn, type CheckInResponse } from './checkin';
import { generateMealPlan } from './mealPlan';

type Props = { session: Session; onUnauthorized: () => void; onOpenNutrition: () => void };

const num = new Intl.NumberFormat('it-IT', { maximumFractionDigits: 1 });
const day = (iso: string) => new Date(`${iso}T12:00:00`).toLocaleDateString('it-IT', { day: 'numeric', month: 'short' });

/** Check-in della settimana conclusa: aperto se non ancora letto, poi in forma compatta. */
export function CheckInCard({ session, onUnauthorized, onOpenNutrition }: Props) {
  const [data, setData] = useState<CheckInResponse | null>(null);
  const [open, setOpen] = useState(false);
  const [menu, setMenu] = useState<'idle' | 'busy' | 'done' | 'error'>('idle');

  useEffect(() => {
    let cancelled = false;
    fetchLatestCheckIn(session.token)
      .then(r => {
        if (cancelled || !r) return;
        setData(r);
        setOpen(!r.seen);
      })
      .catch(err => !cancelled && statusOf(err) === 401 && onUnauthorized());
    return () => {
      cancelled = true;
    };
  }, [session.token, onUnauthorized]);

  if (!data) return null;
  const c = data.checkIn;

  function toggle() {
    const next = !open;
    setOpen(next);
    if (!next && !data!.seen) {
      void markCheckInSeen(session.token, c.weekStart).catch(() => undefined);
      setData({ ...data!, seen: true });
    }
  }

  async function regenerate() {
    setMenu('busy');
    try {
      await generateMealPlan(session.token);
      setMenu('done');
    } catch (err) {
      if (statusOf(err) === 401) return onUnauthorized();
      setMenu('error');
    }
  }

  return (
    <section className={`card checkin${data.seen ? '' : ' new'}`} aria-labelledby="checkin-title">
      <div className="card-head">
        <h3 id="checkin-title">
          <ClipboardCheck size={18} aria-hidden="true" /> Check-in della settimana
          {!data.seen && <span className="coach-badge">Nuovo</span>}
        </h3>
        <span className="card-sub">{day(c.weekStart)} – {day(c.weekEnd)}</span>
      </div>

      <dl className="checkin-stats">
        <Stat label="Peso medio" value={c.weight.avgKg === null ? '—' : `${num.format(c.weight.avgKg)} kg`}
          detail={c.weight.changeKg === null ? `${c.weight.weighIns} pesate` : `${c.weight.changeKg > 0 ? '+' : c.weight.changeKg < 0 ? '−' : ''}${num.format(Math.abs(c.weight.changeKg))} kg sulla settimana prima`} />
        <Stat label="Calorie medie" value={c.nutrition.avgKcal === null ? '—' : `${num.format(c.nutrition.avgKcal)} kcal`}
          detail={`obiettivo ${num.format(c.nutrition.targetKcal)} · ${c.nutrition.daysLogged}/7 giorni registrati`} />
        <Stat label="Proteine medie" value={c.nutrition.avgProteinG === null ? '—' : `${c.nutrition.avgProteinG} g`}
          detail={`obiettivo ${c.nutrition.targetProteinG} g`} />
        <Stat label="Allenamenti" value={c.training.target ? `${c.training.sessions}/${c.training.target}` : String(c.training.sessions)}
          detail={c.training.minutes > 0 ? `${c.training.minutes} minuti` : 'previsti dal profilo'} />
      </dl>

      {open && <Details c={c} />}

      {open && c.menuOutdated && (
        <div className="checkin-menu">
          {menu === 'done' ? (
            <p className="muted-note">Menu aggiornato con i nuovi obiettivi.{' '}
              <button type="button" className="link-button inline" onClick={onOpenNutrition}>Vedi il menu</button></p>
          ) : (
            <button type="button" className="secondary compact" onClick={() => void regenerate()} disabled={menu === 'busy'}>
              <RefreshCw size={15} /> {menu === 'busy' ? 'Preparo il menu…' : 'Rigenera il menu con i nuovi obiettivi'}
            </button>
          )}
          {menu === 'error' && <p role="alert" className="status error">Non sono riuscito a rigenerare il menu. Riprova dalla sezione Alimentazione.</p>}
        </div>
      )}

      <button type="button" className="link-button" onClick={toggle} aria-expanded={open}>
        {open ? (data.seen ? 'Chiudi' : 'Fatto, chiudi') : 'Leggi il check-in'}
      </button>
    </section>
  );
}

function Stat({ label, value, detail }: { label: string; value: string; detail: string }) {
  return (
    <div>
      <dt>{label}</dt>
      <dd>{value}</dd>
      <dd className="muted-note">{detail}</dd>
    </div>
  );
}

function Details({ c }: { c: CheckIn }) {
  return (
    <div className="checkin-details">
      {c.highlights.length > 0 && (
        <ul className="checkin-list good" aria-label="Cosa è andato bene">
          {c.highlights.map(h => (
            <li key={h}><Sparkle size={15} aria-hidden="true" /> {h}</li>
          ))}
        </ul>
      )}
      {c.suggestions.length > 0 && (
        <ul className="checkin-list" aria-label="Per la prossima settimana">
          {c.suggestions.map(s => (
            <li key={s}><Lightbulb size={15} aria-hidden="true" /> {s}</li>
          ))}
        </ul>
      )}
      {c.highlights.length === 0 && c.suggestions.length === 0 && (
        <p className="muted">Pochi dati per un riepilogo: registra pasti, peso e allenamenti durante la settimana.</p>
      )}
      {c.targets.tdeeSource === 'OBSERVED' && c.targets.observedTdeeKcal && (
        <p className="muted-note">Il fabbisogno è calcolato sui tuoi dati reali: circa {num.format(c.targets.observedTdeeKcal)} kcal al giorno.</p>
      )}
    </div>
  );
}
