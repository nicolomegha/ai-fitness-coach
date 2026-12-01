import { CheckInCard } from './CheckInCard';
import { useCallback, useEffect, useState, type ReactNode } from 'react';
import { ArrowRight, CheckCircle2, Dumbbell, Flame, Play, Scale, Sparkles, UserRound, Utensils } from 'lucide-react';
import { statusOf, type Session } from './auth';
import { KcalWeekChart } from './KcalWeekChart';
import { fmt, fmt1 } from './nutrition';
import { fetchOverview, weekdayLabel, type Overview } from './overview';

export type View = 'home' | 'progress' | 'nutrition' | 'training' | 'profile';

type Props = {
  session: Session;
  onUnauthorized: () => void;
  onNavigate: (view: View) => void;
  children?: ReactNode;
  dataVersion?: number;
};

export function HomePage({ session, onUnauthorized, onNavigate, children, dataVersion = 0 }: Props) {
  const [data, setData] = useState<Overview | null>(null);
  const [error, setError] = useState(false);

  const load = useCallback(async () => {
    try {
      setData(await fetchOverview(session.token));
      setError(false);
    } catch (err) {
      if (statusOf(err) === 401) onUnauthorized();
      else setError(true);
    }
  }, [session.token, onUnauthorized]);

  useEffect(() => {
    void load();
  }, [load, dataVersion]);

  const now = new Date();
  const greeting = now.getHours() < 13 ? 'Buongiorno' : now.getHours() < 18 ? 'Buon pomeriggio' : 'Buonasera';

  return (
    <main className="app">
      <div className="dash">
        <div className="dash-head">
          <div>
            <span className="eyebrow">{now.toLocaleDateString('it-IT', { weekday: 'long', day: 'numeric', month: 'long' }).toUpperCase()}</span>
            <h2>{greeting}</h2>
          </div>
        </div>

        {error && (
          <div role="alert" className="status error">
            Non riesco a caricare la panoramica. Controlla che il backend sia avviato.{' '}
            <button type="button" className="link-button inline" onClick={() => void load()}>
              Riprova
            </button>
          </div>
        )}

        {data && !data.hasProfile && (
          <section className="card onboarding-cta" aria-labelledby="onboarding-title">
            <span className="eyebrow">PRIMO PASSO</span>
            <h3 id="onboarding-title">Raccontaci di te</h3>
            <p className="muted">
              Bastano pochi dati (altezza, peso, obiettivo, allenamenti a settimana) per calcolare i tuoi obiettivi di
              calorie e allenamento.
            </p>
            <button type="button" className="primary compact" onClick={() => onNavigate('profile')}>
              <UserRound size={17} /> Compila il profilo
            </button>
          </section>
        )}

        {data?.hasProfile && (
          <CheckInCard session={session} onUnauthorized={onUnauthorized} onOpenNutrition={() => onNavigate('nutrition')} />
        )}

        {data === null ? (
          !error && <p className="muted">Carico la tua giornata…</p>
        ) : (
          <>
            <div className="tiles home-tiles">
              <TodayFood data={data} onOpen={() => onNavigate('nutrition')} />
              <NextWorkout data={data} onOpen={() => onNavigate('training')} />
              <WeightTile data={data} onOpen={() => onNavigate('progress')} />
            </div>
            <WeekCard data={data} />
          </>
        )}
      </div>

      <aside className="side">
        {data && <CoachTip data={data} onOpen={() => onNavigate('progress')} />}
        {children}
      </aside>
    </main>
  );
}

function TodayFood({ data, onOpen }: { data: Overview; onOpen: () => void }) {
  const t = data.targets;
  const kcal = data.todayNutrition.kcal;
  const pct = t ? Math.min(100, Math.round((kcal / t.calories) * 100)) : 0;
  const remaining = t ? t.calories - kcal : null;
  return (
    <section className="tile home-tile" aria-labelledby="home-food">
      <span className="tile-label" id="home-food">
        <Flame size={16} /> Calorie di oggi
      </span>
      <strong className="tile-value">
        {fmt(kcal)} {t && <span className="unit">/ {fmt(t.calories)}</span>}
      </strong>
      {t && (
        <div className="progress" role="progressbar" aria-label="Calorie di oggi" aria-valuemin={0} aria-valuemax={100} aria-valuenow={pct}>
          <span className="progress-fill" style={{ width: `${pct}%` }} />
        </div>
      )}
      <span className="tile-sub">
        {t
          ? `${remaining! >= 0 ? `ne restano ${fmt(remaining!)}` : `${fmt(-remaining!)} oltre`} · proteine ${fmt(data.todayNutrition.proteinG)} / ${fmt(t.proteinG)} g`
          : data.todayEntries > 0
            ? `${data.todayEntries} alimenti registrati`
            : 'nessun pasto registrato'}
      </span>
      <button type="button" className="tile-action" onClick={onOpen}>
        <Utensils size={14} /> {data.todayEntries > 0 ? 'Apri il diario' : 'Aggiungi un pasto'}
      </button>
    </section>
  );
}

function NextWorkout({ data, onOpen }: { data: Overview; onOpen: () => void }) {
  const w = data.week;
  const target = w.targetPerWeek;
  const allDone = w.planSessions > 0 && w.next === null;
  return (
    <section className="tile home-tile" aria-labelledby="home-workout">
      <span className="tile-label" id="home-workout">
        <Dumbbell size={16} /> Allenamento
      </span>
      <strong className="tile-value home-workout-name">
        {w.next ? w.next.name : allDone ? 'Settimana completata' : w.planSessions === 0 ? 'Nessun piano' : '—'}
      </strong>
      <span className="tile-sub">
        {allDone && <CheckCircle2 size={14} aria-hidden="true" />}
        {w.next ? `sessione ${w.next.day} · ${w.next.exercises} esercizi · ` : ''}
        {target !== null ? `${w.sessionsThisWeek} / ${target} questa settimana` : `${w.sessionsThisWeek} questa settimana`}
      </span>
      <button type="button" className="tile-action" onClick={onOpen}>
        {w.next ? (
          <>
            <Play size={14} /> Inizia
          </>
        ) : w.planSessions === 0 ? (
          <>
            <ArrowRight size={14} /> Crea il piano
          </>
        ) : (
          <>
            <ArrowRight size={14} /> Vai agli allenamenti
          </>
        )}
      </button>
    </section>
  );
}

function WeightTile({ data, onOpen }: { data: Overview; onOpen: () => void }) {
  const w = data.weight;
  return (
    <section className="tile home-tile" aria-labelledby="home-weight">
      <span className="tile-label" id="home-weight">
        <Scale size={16} /> Peso
      </span>
      <strong className="tile-value">
        {w ? fmt1(w.latestKg) : '—'} {w && <span className="unit">kg</span>}
      </strong>
      <span className="tile-sub">
        {!w
          ? 'nessuna pesata'
          : w.change7dKg !== null
            ? `${w.change7dKg > 0 ? '+' : w.change7dKg < 0 ? '−' : ''}${fmt1(Math.abs(w.change7dKg))} kg in una settimana`
            : `ultima pesata ${w.latestDate === data.today ? 'oggi' : weekdayLabel(w.latestDate)}`}
      </span>
      <button type="button" className="tile-action" onClick={onOpen}>
        <ArrowRight size={14} /> {w?.latestDate === data.today ? 'Vedi i progressi' : 'Registra il peso'}
      </button>
    </section>
  );
}

function WeekCard({ data }: { data: Overview }) {
  const logged = data.days.filter(d => d.kcal !== null).length;
  const workouts = data.days.reduce((n, d) => n + d.workouts, 0);
  return (
    <section className="card home-week" aria-labelledby="home-week-title">
      <div className="card-head">
        <h3 id="home-week-title">La tua settimana</h3>
        <span className="card-sub">calorie al giorno</span>
      </div>
      <KcalWeekChart days={data.days} target={data.targets?.calories ?? null} today={data.today} />
      <p className="muted week-facts">
        Diario: <strong>{logged}/7</strong> giorni
        {data.loggingStreak > 1 && ` · ${data.loggingStreak} giorni di fila`} · Allenamenti negli ultimi 7 giorni:{' '}
        <strong>{workouts}</strong>
        {data.week.targetPerWeek !== null && ` (obiettivo ${data.week.targetPerWeek} a settimana)`}
      </p>
      <div className="table-wrap">
        <table className="week-table">
          <caption className="sr-only">Ultimi 7 giorni: calorie, proteine, allenamenti e peso</caption>
          <thead>
            <tr>
              <th scope="col">
                <span className="sr-only">Valore</span>
              </th>
              {data.days.map(d => (
                <th key={d.date} scope="col" className="num">
                  {d.date === data.today ? 'oggi' : weekdayLabel(d.date)}
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            <tr>
              <th scope="row">kcal</th>
              {data.days.map(d => (
                <td key={d.date} className="num">{d.kcal !== null ? fmt(d.kcal) : <span className="empty">—</span>}</td>
              ))}
            </tr>
            <tr>
              <th scope="row">Proteine</th>
              {data.days.map(d => (
                <td key={d.date} className="num">{d.proteinG !== null ? `${fmt(d.proteinG)} g` : <span className="empty">—</span>}</td>
              ))}
            </tr>
            <tr>
              <th scope="row">Allenam.</th>
              {data.days.map(d => (
                <td key={d.date} className="num">
                  {d.workouts > 0 ? (
                    <span className="workout-done" title={d.minutes ? `${d.minutes} min` : undefined}>
                      <Dumbbell size={14} aria-hidden="true" />
                      <span className="sr-only">sì</span>
                      {d.workouts > 1 && ` ×${d.workouts}`}
                    </span>
                  ) : (
                    <span className="empty">—</span>
                  )}
                </td>
              ))}
            </tr>
            <tr>
              <th scope="row">Peso</th>
              {data.days.map(d => (
                <td key={d.date} className="num">{d.weightKg !== null ? fmt1(d.weightKg) : <span className="empty">—</span>}</td>
              ))}
            </tr>
          </tbody>
        </table>
      </div>
    </section>
  );
}

function CoachTip({ data, onOpen }: { data: Overview; onOpen: () => void }) {
  const c = data.coach;
  return (
    <section className="card coach" aria-labelledby="home-coach">
      <div className="card-head">
        <h3 id="home-coach">
          <Sparkles size={18} aria-hidden="true" /> Il consiglio del coach
        </h3>
        {c && (
          <span className="card-sub">{new Date(c.createdAt).toLocaleDateString('it-IT', { day: 'numeric', month: 'short' })}</span>
        )}
      </div>
      {c ? (
        <>
          <p className="coach-summary">{c.summary}</p>
          {c.title && (
            <ul className="coach-suggestions">
              <li>
                <Sparkles size={16} aria-hidden="true" />
                <div>
                  <strong>{c.title}</strong>
                  {c.detail}
                </div>
              </li>
            </ul>
          )}
        </>
      ) : (
        <p className="muted">Chiedi al coach un consiglio: legge peso, pasti e allenamenti e ti dice su cosa concentrarti.</p>
      )}
      <div className="coach-actions">
        <button type="button" className="secondary compact" onClick={onOpen}>
          <ArrowRight size={15} /> {c ? 'Tutti i consigli' : 'Chiedi un consiglio'}
        </button>
      </div>
    </section>
  );
}
