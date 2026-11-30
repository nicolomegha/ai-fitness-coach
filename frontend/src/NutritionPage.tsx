import { useCallback, useEffect, useState, type ReactNode } from 'react';
import { CalendarDays, ChefHat, NotebookPen, ChevronLeft, ChevronRight, Plus, Trash2, Utensils } from 'lucide-react';
import { statusOf, type Session } from './auth';
import { AddFoodPanel } from './AddFoodPanel';
import { MealPlanView } from './MealPlanView';

const TAB_KEY = 'formaai.nutrition.tab';
import {
  MEALS,
  addDays,
  dayLabel,
  deleteEntry,
  fetchDay,
  fetchHistory,
  fmt,
  fmt1,
  isoDate,
  sumNutrients,
  type Day,
  type Entry,
  type History,
  type Meal,
} from './nutrition';

type Props = {
  session: Session;
  onUnauthorized: () => void;
  /** Colonna laterale (pannello profilo). */
  children?: ReactNode;
  /** Cambia quando cambiano profilo o peso: gli obiettivi del giorno si ricalcolano. */
  dataVersion?: number;
};

export function NutritionPage({ session, onUnauthorized, children, dataVersion = 0 }: Props) {
  const today = isoDate(new Date());
  const [date, setDate] = useState(today);
  const [day, setDay] = useState<Day | null>(null);
  const [history, setHistory] = useState<History | null>(null);
  const [error, setError] = useState(false);
  const [adding, setAdding] = useState<Meal | null>(null);
  const [tab, setTab] = useState<'diary' | 'plan'>(() => {
    try {
      return sessionStorage.getItem(TAB_KEY) === 'plan' ? 'plan' : 'diary';
    } catch {
      return 'diary';
    }
  });

  function changeTab(next: 'diary' | 'plan') {
    setTab(next);
    try {
      sessionStorage.setItem(TAB_KEY, next);
    } catch {
      // Storage non disponibile: la scheda scelta vale fino al ricaricamento.
    }
  }

  const handle = useCallback(
    (err: unknown) => {
      if (statusOf(err) === 401) onUnauthorized();
      else setError(true);
    },
    [onUnauthorized],
  );

  const loadDay = useCallback(async () => {
    try {
      setDay(await fetchDay(session.token, date));
      setError(false);
    } catch (err) {
      handle(err);
    }
  }, [session.token, date, handle]);

  const loadHistory = useCallback(async () => {
    try {
      setHistory(await fetchHistory(session.token, 7));
    } catch (err) {
      handle(err);
    }
  }, [session.token, handle]);

  useEffect(() => {
    setDay(null);
    setAdding(null);
  }, [date]);

  useEffect(() => {
    void loadDay();
  }, [loadDay, dataVersion]);

  useEffect(() => {
    void loadHistory();
  }, [loadHistory, dataVersion]);

  async function refresh() {
    await Promise.all([loadDay(), loadHistory()]);
  }

  async function handleDelete(id: string) {
    try {
      await deleteEntry(session.token, id);
      await refresh();
    } catch (err) {
      handle(err);
    }
  }

  return (
    <main className="app">
      <div className="dash">
        <div className="dash-head">
          <div>
            <span className="eyebrow">{tab === 'diary' ? 'DIARIO ALIMENTARE' : 'MENU CONSIGLIATO'}</span>
            <h2>Alimentazione</h2>
          </div>
          {tab === 'diary' && (
          <div className="date-nav" role="group" aria-label="Giorno">
            <button type="button" onClick={() => setDate(addDays(date, -1))} aria-label="Giorno precedente">
              <ChevronLeft size={18} />
            </button>
            <label className="date-pick">
              <CalendarDays size={15} aria-hidden="true" />
              <span>{dayLabel(date, today)}</span>
              <input
                type="date"
                aria-label="Scegli il giorno"
                value={date}
                max={today}
                onChange={e => e.target.value && setDate(e.target.value)}
              />
            </label>
            <button
              type="button"
              onClick={() => setDate(addDays(date, 1))}
              disabled={date >= today}
              aria-label="Giorno successivo"
            >
              <ChevronRight size={18} />
            </button>
          </div>
          )}
        </div>

        <div className="segmented nutrition-tabs" role="tablist" aria-label="Vista">
          <button type="button" role="tab" aria-selected={tab === 'diary'} onClick={() => changeTab('diary')}>
            <NotebookPen size={15} aria-hidden="true" /> Diario
          </button>
          <button type="button" role="tab" aria-selected={tab === 'plan'} onClick={() => changeTab('plan')}>
            <ChefHat size={15} aria-hidden="true" /> Menu settimanale
          </button>
        </div>

        {tab === 'plan' ? (
          <MealPlanView
            session={session}
            onUnauthorized={onUnauthorized}
            onApplied={() => {
              // I pasti aggiunti vanno nel diario di oggi: lo si mostra aggiornato tornando al diario.
              setDate(today);
              void refresh();
            }}
          />
        ) : (
        <>

        {error && (
          <div role="alert" className="status error">
            Non riesco a caricare il diario. Controlla che il backend sia avviato.{' '}
            <button type="button" className="link-button inline" onClick={() => void refresh()}>
              Riprova
            </button>
          </div>
        )}

        <DayProgress day={day} />

        {MEALS.map(m => {
          const entries = day?.entries.filter(e => e.meal === m.value) ?? [];
          const kcal = sumNutrients(entries).kcal;
          return (
            <section key={m.value} className="card meal" aria-labelledby={`meal-${m.value}`}>
              <div className="card-head">
                <h3 id={`meal-${m.value}`}>{m.label}</h3>
                <span className="card-sub">{entries.length > 0 ? `${fmt(kcal)} kcal` : ''}</span>
              </div>
              {entries.length > 0 && (
                <ul className="entries">
                  {entries.map(e => (
                    <EntryRow key={e.id} entry={e} onDelete={() => handleDelete(e.id)} />
                  ))}
                </ul>
              )}
              {adding === m.value ? (
                <AddFoodPanel
                  session={session}
                  meal={m.value}
                  date={date}
                  onAdded={() => {
                    setAdding(null);
                    void refresh();
                  }}
                  onClose={() => setAdding(null)}
                  onUnauthorized={onUnauthorized}
                />
              ) : (
                <button type="button" className="add-button" onClick={() => setAdding(m.value)} disabled={day === null}>
                  <Plus size={16} /> Aggiungi a {m.label.toLowerCase()}
                </button>
              )}
            </section>
          );
        })}
        </>
        )}
      </div>

      <aside className="side">
        <WeekCard history={history} today={today} onPick={setDate} />
        {children}
      </aside>
    </main>
  );
}

function DayProgress({ day }: { day: Day | null }) {
  if (day === null) {
    return (
      <section className="card">
        <p className="muted">Carico il diario…</p>
      </section>
    );
  }
  const t = day.targets;
  const rows = [
    { label: 'Proteine', value: day.totals.proteinG, target: t?.proteinG, cls: 'protein' },
    { label: 'Carboidrati', value: day.totals.carbsG, target: t?.carbsG, cls: 'carbs' },
    { label: 'Grassi', value: day.totals.fatG, target: t?.fatG, cls: 'fat' },
    { label: 'Fibre', value: day.totals.fiberG, target: t?.fiberG, cls: 'fiber' },
  ];
  const remaining = t ? t.calories - day.totals.kcal : null;

  return (
    <section className="card day-progress" aria-labelledby="day-progress-title">
      <div className="card-head">
        <h3 id="day-progress-title">
          <Utensils size={18} aria-hidden="true" /> Il tuo giorno
        </h3>
        {t && <span className="card-sub">obiettivo {fmt(t.calories)} kcal</span>}
      </div>
      <div className="kcal-row">
        <div>
          <strong className="targets-kcal">{fmt(day.totals.kcal)}</strong> <span className="unit">kcal mangiate</span>
        </div>
        {remaining !== null && (
          <span className="tile-sub">
            {remaining >= 0 ? `ne restano ${fmt(remaining)}` : `${fmt(-remaining)} oltre l'obiettivo`}
          </span>
        )}
      </div>
      {t && <Progress value={day.totals.kcal} target={t.calories} label="Calorie" cls="kcal" />}

      <div className="macro-progress">
        {rows.map(r => (
          <div key={r.label}>
            <div className="macro-progress-head">
              <span>{r.label}</span>
              <span>
                <strong>{fmt1(r.value)}</strong>
                {r.target !== undefined && ` / ${fmt(r.target)}`} g
              </span>
            </div>
            {r.target !== undefined && <Progress value={r.value} target={r.target} label={r.label} cls={r.cls} />}
          </div>
        ))}
      </div>
      {!t && (
        <p className="muted">
          Completa il tuo profilo (icona in alto a destra), con sesso e attività quotidiana, per confrontare i pasti con i tuoi obiettivi.
        </p>
      )}
    </section>
  );
}

/** Barra di avanzamento: piena al 100%, oltre mostra solo il testo. Colore = macronutriente, mai stato. */
function Progress({ value, target, label, cls }: { value: number; target: number; label: string; cls: string }) {
  const pct = target > 0 ? Math.round((value / target) * 100) : 0;
  return (
    <div
      className="progress"
      role="progressbar"
      aria-label={label}
      aria-valuemin={0}
      aria-valuemax={100}
      aria-valuenow={Math.min(100, pct)}
      aria-valuetext={`${pct}% dell'obiettivo`}
    >
      <span className={`progress-fill ${cls}`} style={{ width: `${Math.min(100, pct)}%` }} />
    </div>
  );
}

function EntryRow({ entry, onDelete }: { entry: Entry; onDelete: () => Promise<void> }) {
  const [confirm, setConfirm] = useState(false);
  const [busy, setBusy] = useState(false);
  return (
    <li className="entry">
      <div className="entry-main">
        <span className="entry-name">
          {entry.name}
          {entry.brand && <small> · {entry.brand}</small>}
          {entry.source === 'AI' && <span className="coach-badge">stima AI</span>}
        </span>
        <span className="entry-meta">
          {entry.grams !== null && entry.grams !== undefined && `${fmt1(entry.grams)} g · `}P {fmt1(entry.proteinG)} · C{' '}
          {fmt1(entry.carbsG)} · G {fmt1(entry.fatG)}
        </span>
      </div>
      <span className="entry-kcal">{fmt(entry.kcal)} kcal</span>
      <button
        type="button"
        className={`delete-button${confirm ? ' confirm' : ''}`}
        disabled={busy}
        onClick={async () => {
          if (!confirm) {
            setConfirm(true);
            return;
          }
          setBusy(true);
          await onDelete();
        }}
        onBlur={() => setConfirm(false)}
        aria-label={confirm ? `Conferma: elimina ${entry.name}` : `Elimina ${entry.name}`}
      >
        <Trash2 size={14} /> {confirm ? 'Conferma' : ''}
      </button>
    </li>
  );
}

function WeekCard({ history, today, onPick }: { history: History | null; today: string; onPick: (d: string) => void }) {
  const days = Array.from({ length: 7 }, (_, i) => addDays(today, i - 6));
  const byDate = new Map(history?.days.map(d => [d.date, d]) ?? []);
  const target = history?.targets;

  return (
    <section className="card week" aria-labelledby="week-title">
      <div className="card-head">
        <h3 id="week-title">Ultimi 7 giorni</h3>
        {target && <span className="card-sub">obiettivo {fmt(target.calories)} kcal</span>}
      </div>
      {history === null ? (
        <p className="muted">Carico…</p>
      ) : (
        <>
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th scope="col">Giorno</th>
                  <th scope="col" className="num">kcal</th>
                  <th scope="col" className="num">Proteine</th>
                </tr>
              </thead>
              <tbody>
                {days.map(d => {
                  const s = byDate.get(d);
                  return (
                    <tr key={d}>
                      <th scope="row">
                        <button type="button" className="link-button day-link" onClick={() => onPick(d)}>
                          {dayLabel(d, today)}
                        </button>
                      </th>
                      <td className="num">{s ? fmt(s.totals.kcal) : <span className="empty">—</span>}</td>
                      <td className="num">{s ? `${fmt(s.totals.proteinG)} g` : <span className="empty">—</span>}</td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
          {history.averages ? (
            <p className="muted">
              {history.days.length === 1
                ? "Media nell'unico giorno registrato"
                : `Media nei ${history.days.length} giorni registrati`}
              :{' '}
              <strong>{fmt(history.averages.kcal)} kcal</strong> e {fmt(history.averages.proteinG)} g di proteine
              {target && ` (obiettivo ${fmt(target.calories)} kcal e ${fmt(target.proteinG)} g)`}.
            </p>
          ) : (
            <p className="muted">Ancora nessun pasto registrato questa settimana.</p>
          )}
        </>
      )}
    </section>
  );
}
