import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react';
import { CheckCircle2, Circle, ClipboardList, Dumbbell, Lightbulb, Play, Plus, RefreshCw, Trash2, TrendingUp, Upload } from 'lucide-react';
import { statusOf, type Session } from './auth';
import { addDays, dayLabel, fmt, fmt1, isoDate } from './nutrition';
import { WeightChart } from './WeightChart';
import { WorkoutForm } from './WorkoutForm';
import { PlanImport } from './PlanImport';
import { PreferencesForm, PreferencesSummary } from './TrainingPreferences';
import { WorkoutSession } from './WorkoutSession';
import { clearLiveSession, fetchSessionPrep, loadLiveSession, startSession, type LiveSession } from './liveSession';
import {
  createWorkout,
  deleteWorkout,
  fetchExercises,
  activityLabel,
  fetchPlan,
  fetchPreferences,
  fetchProgress,
  fetchSummary,
  fetchUsedExercises,
  fetchWorkouts,
  formatSet,
  generatePlan,
  trainingErrorText,
  type Exercise,
  type PlanSession,
  type PlanState,
  type Progress,
  type Summary,
  type TrainingPreferences,
  type UsedExercise,
  type Workout,
  type WorkoutInput,
} from './training';

type Props = {
  session: Session;
  onUnauthorized: () => void;
  children?: ReactNode;
  dataVersion?: number;
};

const HISTORY_DAYS = 30;

/** "23 nov" da yyyy-mm-dd, senza problemi di fuso orario. */
function shortDate(iso: string) {
  return new Date(`${iso}T12:00:00`).toLocaleDateString('it-IT', { day: 'numeric', month: 'short' });
}

export function TrainingPage({ session, onUnauthorized, children, dataVersion = 0 }: Props) {
  const today = isoDate(new Date());
  const [catalog, setCatalog] = useState<Exercise[]>([]);
  const [plan, setPlan] = useState<PlanState | null>(null);
  const [prefs, setPrefs] = useState<TrainingPreferences | null>(null);
  const [workouts, setWorkouts] = useState<Workout[] | null>(null);
  const [summary, setSummary] = useState<Summary | null>(null);
  const [used, setUsed] = useState<UsedExercise[]>([]);
  const [form, setForm] = useState<{ fromPlan: { planId: string; session: PlanSession } | null } | null>(null);
  const [error, setError] = useState(false);
  const [saved, setSaved] = useState(false);
  // Sessione guidata in corso (ripresa anche dopo un ricaricamento).
  const [live, setLive] = useState<LiveSession | null>(() => loadLiveSession(session.id));
  const [startError, setStartError] = useState('');

  const fail = useCallback(
    (err: unknown) => {
      if (statusOf(err) === 401) onUnauthorized();
      else setError(true);
    },
    [onUnauthorized],
  );

  const load = useCallback(async () => {
    try {
      const [p, w, s, u] = await Promise.all([
        fetchPlan(session.token),
        fetchWorkouts(session.token, addDays(today, -(HISTORY_DAYS - 1)), today),
        fetchSummary(session.token, 8),
        fetchUsedExercises(session.token),
      ]);
      setPlan(p);
      setWorkouts(w);
      setSummary(s);
      setUsed(u);
      setError(false);
    } catch (err) {
      fail(err);
    }
  }, [session.token, today, fail]);

  useEffect(() => {
    void load();
  }, [load, dataVersion]);

  useEffect(() => {
    fetchExercises(session.token).then(setCatalog).catch(fail);
  }, [session.token, fail]);

  useEffect(() => {
    fetchPreferences(session.token).then(setPrefs).catch(fail);
  }, [session.token, fail, dataVersion]);

  async function save(input: WorkoutInput) {
    try {
      await createWorkout(session.token, input);
    } catch (err) {
      if (statusOf(err) === 401) {
        onUnauthorized();
        return;
      }
      throw new Error(trainingErrorText(err));
    }
    setForm(null);
    setLive(null);
    setSaved(true);
    await load();
  }

  async function remove(id: string) {
    try {
      await deleteWorkout(session.token, id);
      await load();
    } catch (err) {
      fail(err);
    }
  }

  /** Allenamento libero: modulo completo. Sessione del piano: modalità allenamento guidata. */
  async function start(fromPlan: { planId: string; session: PlanSession } | null) {
    setSaved(false);
    setStartError('');
    window.scrollTo?.({ top: 0, behavior: 'smooth' });
    if (!fromPlan) {
      setForm({ fromPlan: null });
      return;
    }
    if (live) return; // c'è già una sessione in corso: resta quella
    try {
      const prep = await fetchSessionPrep(session.token, fromPlan.planId, fromPlan.session.day);
      setForm(null);
      setLive(startSession(prep));
    } catch (err) {
      if (statusOf(err) === 401) return onUnauthorized();
      // Senza preparazione (es. server irraggiungibile) si registra con il modulo, già compilato dal piano.
      setStartError('Non riesco a preparare la sessione guidata: registrala con il modulo.');
      setForm({ fromPlan });
    }
  }

  /** Dalla sessione guidata al modulo completo, con gli esercizi della stessa sessione del piano. */
  function manualFromLive() {
    if (!live) return;
    const planSession = plan?.plan?.id === live.planId ? plan.plan.content.sessions.find(x => x.day === live.day) : undefined;
    clearLiveSession(session.id);
    setLive(null);
    setForm({ fromPlan: planSession ? { planId: live.planId, session: planSession } : null });
  }

  return (
    <main className="app">
      <div className="dash">
        <div className="dash-head">
          <div>
            <h2>Allenamenti</h2>
          </div>
          {!form && !live && (
            <button type="button" className="primary compact head-action" onClick={() => void start(null)} disabled={catalog.length === 0}>
              <Plus size={17} /> Registra allenamento
            </button>
          )}
        </div>

        {error && (
          <div role="alert" className="status error">
            Non riesco a caricare gli allenamenti. Controlla che il backend sia avviato.{' '}
            <button type="button" className="link-button inline" onClick={() => void load()}>
              Riprova
            </button>
          </div>
        )}
        {saved && (
          <div role="status" className="status">
            Allenamento salvato.
          </div>
        )}

        {startError && <div role="alert" className="status error">{startError}</div>}
        {live && (
          <WorkoutSession
            key={`${live.planId}-${live.day}-${live.startedAt}`}
            userId={session.id}
            initial={live}
            onFinish={save}
            onCancel={() => setLive(null)}
            onManual={manualFromLive}
          />
        )}

        {form && (
          <WorkoutForm
            key={form.fromPlan ? `${form.fromPlan.planId}-${form.fromPlan.session.day}` : 'free'}
            catalog={catalog}
            fromPlan={form.fromPlan}
            onSubmit={save}
            onCancel={() => setForm(null)}
          />
        )}

        <WeekCard state={plan} onStart={p => void start(p)} />
        <PlanCard
          session={session}
          state={plan}
          catalog={catalog}
          prefs={prefs}
          onPrefsSaved={setPrefs}
          onGenerated={p => setPlan(p)}
          onUnauthorized={onUnauthorized}
          onStart={p => void start(p)}
        />
        <HistoryCard workouts={workouts} today={today} onDelete={remove} />
      </div>

      <aside className="side">
        <ProgressCard session={session} used={used} onUnauthorized={onUnauthorized} />
        <WeeksCard summary={summary} />
        {children}
      </aside>
    </main>
  );
}

// -------------------------------------------------------------------------------- settimana

function WeekCard({ state, onStart }: { state: PlanState | null; onStart: (p: { planId: string; session: PlanSession }) => void }) {
  if (!state) {
    return (
      <section className="card">
        <p className="muted">Carico la settimana…</p>
      </section>
    );
  }
  const target = state.targetPerWeek;
  const done = state.sessionsThisWeek;
  const plan = state.plan;

  return (
    <section className="card week-card" aria-labelledby="week-card-title">
      <div className="card-head">
        <h3 id="week-card-title">
          <Dumbbell size={18} aria-hidden="true" /> Questa settimana
        </h3>
        <span className="card-sub">
          {shortDate(state.weekStart)} – {shortDate(state.weekEnd)}
        </span>
      </div>
      <div className="kcal-row">
        <div>
          <strong className="targets-kcal">{done}</strong>
          {target !== null && <span className="unit"> / {target}</span>} <span className="unit">allenamenti</span>
        </div>
        {target !== null && target > 0 && (
          <span className="tile-sub">{done >= target ? 'Obiettivo della settimana raggiunto' : `ne mancano ${target - done}`}</span>
        )}
      </div>
      {target !== null && target > 0 && (
        <div
          className="progress"
          role="progressbar"
          aria-label="Allenamenti della settimana"
          aria-valuemin={0}
          aria-valuemax={target}
          aria-valuenow={Math.min(done, target)}
        >
          <span className="progress-fill" style={{ width: `${Math.min(100, (done / target) * 100)}%` }} />
        </div>
      )}

      {plan && (
        <ul className="plan-checklist">
          {plan.content.sessions.map(s => {
            const completed = state.completedPlanDays.includes(s.day);
            return (
              <li key={s.day} className={completed ? 'done' : ''}>
                {completed ? <CheckCircle2 size={18} aria-hidden="true" /> : <Circle size={18} aria-hidden="true" />}
                <span>
                  <strong>
                    {s.day}. {s.name}
                  </strong>
                  <small>{completed ? 'fatta questa settimana' : s.focus}</small>
                </span>
                <button type="button" className="secondary compact" onClick={() => onStart({ planId: plan.id, session: s })}>
                  <Play size={14} /> {completed ? 'Ripeti' : 'Inizia'}
                </button>
              </li>
            );
          })}
        </ul>
      )}
    </section>
  );
}

// ------------------------------------------------------------------------------------- piano

function PlanCard({
  session,
  state,
  catalog,
  prefs,
  onPrefsSaved,
  onGenerated,
  onUnauthorized,
  onStart,
}: {
  session: Session;
  state: PlanState | null;
  catalog: Exercise[];
  prefs: TrainingPreferences | null;
  onPrefsSaved: (p: TrainingPreferences) => void;
  onGenerated: (s: PlanState) => void;
  onUnauthorized: () => void;
  onStart: (p: { planId: string; session: PlanSession }) => void;
}) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [editing, setEditing] = useState(false);
  const [importing, setImporting] = useState(false);
  const plan = state?.plan ?? null;
  const imported = plan?.source === 'IMPORT';
  // Prima volta: senza piano e senza scelte salvate, si parte dalla scelta del tipo di allenamento.
  const showForm = prefs !== null && !importing && (editing || (!plan && !prefs.saved));

  async function generate() {
    setBusy(true);
    setError('');
    try {
      onGenerated(await generatePlan(session.token));
    } catch (err) {
      if (statusOf(err) === 401) onUnauthorized();
      else setError(trainingErrorText(err));
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className="card coach plan" aria-labelledby="plan-title">
      <div className="card-head">
        <h3 id="plan-title">
          <ClipboardList size={18} aria-hidden="true" /> Il tuo piano
        </h3>
        {plan && (
          <span className="card-sub">
            <span className="coach-badge">{plan.source === 'AI' ? 'AI' : imported ? 'La tua scheda' : 'Automatico'}</span>
            {new Date(plan.createdAt).toLocaleDateString('it-IT', { day: 'numeric', month: 'short' })}
          </span>
        )}
      </div>

      {importing && (
        <PlanImport
          session={session}
          catalog={catalog}
          onCancel={() => setImporting(false)}
          onUnauthorized={onUnauthorized}
          onSaved={s => {
            setImporting(false);
            onGenerated(s);
          }}
        />
      )}

      {!plan && state && !importing && (
        <p className="coach-intro muted">
          Un piano settimanale su misura: scegli che allenamento vuoi fare (anche più tipi insieme), con quale attrezzatura e
          per quanto tempo. Tiene conto di obiettivo ed esperienza del profilo e degli allenamenti che registri.
        </p>
      )}

      {prefs && !showForm && !busy && !importing && !imported && <PreferencesSummary prefs={prefs} onEdit={() => setEditing(true)} />}
      {showForm && !busy && (
        <PreferencesForm
          session={session}
          initial={prefs}
          onUnauthorized={onUnauthorized}
          onCancel={plan || prefs.saved ? () => setEditing(false) : undefined}
          onSaved={p => {
            onPrefsSaved(p);
            setEditing(false);
            void generate();
          }}
        />
      )}

      {busy && (
        <div className="coach-thinking" role="status">
          <span className="dot-pulse" aria-hidden="true" /> Preparo il piano…
        </div>
      )}

      {plan && !busy && !importing && (
        <>
          <p className="coach-summary">{plan.content.title}</p>
          {plan.content.summary && <p className="muted">{plan.content.summary}</p>}
          <div className="plan-sessions">
            {plan.content.sessions.map(s => (
              <details key={s.day} className="plan-session">
                <summary>
                  <span>
                    <strong>
                      {s.day}. {s.name}
                    </strong>
                    {s.focus && <small> · {s.focus}</small>}
                    {s.type && (
                      <span className="session-type">
                        {activityLabel(s.type, prefs?.otherActivity)}
                        {s.minutes ? ` · ${s.minutes} min` : ''}
                      </span>
                    )}
                  </span>
                  <span className="muted-note">
                    {s.exercises.length} {s.exercises.length === 1 ? 'voce' : 'voci'}
                  </span>
                </summary>
                <div className="table-wrap">
                  <table>
                    <thead>
                      <tr>
                        <th scope="col">Esercizio</th>
                        <th scope="col" className="num">Serie</th>
                        <th scope="col" className="num">Rip./durata</th>
                        <th scope="col" className="num">Recupero</th>
                      </tr>
                    </thead>
                    <tbody>
                      {s.exercises.map((e, i) => (
                        <tr key={`${e.name}-${i}`}>
                          <th scope="row">
                            {e.name}
                            {e.notes && <small className="plan-note">{e.notes}</small>}
                          </th>
                          <td className="num">{e.sets}</td>
                          <td className="num">{e.reps}</td>
                          <td className="num">{e.restSec > 0 ? `${e.restSec} s` : '—'}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
                <button type="button" className="secondary compact" onClick={() => onStart({ planId: plan.id, session: s })}>
                  <Play size={14} /> Inizia questa sessione
                </button>
              </details>
            ))}
          </div>
          {plan.content.tips.length > 0 && (
            <ul className="coach-suggestions plan-tips">
              {plan.content.tips.map(t => (
                <li key={t}>
                  <Lightbulb size={16} aria-hidden="true" />
                  <div>{t}</div>
                </li>
              ))}
            </ul>
          )}
        </>
      )}

      {error && (
        <div role="alert" className="status error">
          {error}
        </div>
      )}
      {!importing && (
        <div className="coach-actions">
          {!showForm && (
            <button type="button" className="secondary compact" onClick={() => void generate()} disabled={busy || !state}>
              <RefreshCw size={15} /> {plan ? 'Nuovo piano' : 'Crea il mio piano'}
            </button>
          )}
          <button type="button" className="link-button" onClick={() => setImporting(true)} disabled={busy || !state}>
            <Upload size={15} aria-hidden="true" /> {imported ? 'Carica un\'altra scheda' : 'Hai già una scheda? Caricala'}
          </button>
        </div>
      )}
      {!importing && (
        <p className="coach-disclaimer">
          {plan?.source === 'AI'
            ? 'Piano generato dall\'AI (Groq) dai tuoi dati: è un suggerimento, non sostituisce un professionista.'
            : imported
              ? 'Scheda caricata da te: FormaAI tiene traccia di carichi e progressi mentre la segui.'
              : 'Piano costruito con regole di allenamento standard; con la chiave Groq attiva lo prepara l\'AI.'}{' '}
          In caso di dolore o problemi di salute chiedi a un medico.
        </p>
      )}
    </section>
  );
}

// ----------------------------------------------------------------------------------- storico

function HistoryCard({ workouts, today, onDelete }: { workouts: Workout[] | null; today: string; onDelete: (id: string) => Promise<void> }) {
  return (
    <section className="card" aria-labelledby="history-title">
      <div className="card-head">
        <h3 id="history-title">Storico</h3>
        <span className="card-sub">ultimi {HISTORY_DAYS} giorni</span>
      </div>
      {workouts === null ? (
        <p className="muted">Carico…</p>
      ) : workouts.length === 0 ? (
        <p className="muted">Nessun allenamento registrato. Inizia una sessione del piano o registra un allenamento libero.</p>
      ) : (
        <ul className="workout-list">
          {workouts.map(w => (
            <WorkoutItem key={w.id} w={w} today={today} onDelete={() => onDelete(w.id)} />
          ))}
        </ul>
      )}
    </section>
  );
}

function WorkoutItem({ w, today, onDelete }: { w: Workout; today: string; onDelete: () => Promise<void> }) {
  const [confirm, setConfirm] = useState(false);
  const [busy, setBusy] = useState(false);
  const meta = [
    dayLabel(w.performedOn, today),
    w.durationMin ? `${w.durationMin} min` : null,
    `${w.totalSets} serie`,
    w.volumeKg > 0 ? `${fmt(w.volumeKg)} kg sollevati` : null,
    w.perceivedEffort ? `fatica ${w.perceivedEffort}/10` : null,
  ].filter(Boolean);

  return (
    <li className="workout-item">
      <details>
        <summary>
          <span className="entry-main">
            <span className="entry-name">
              {w.title}
              {w.planDay && <span className="coach-badge">piano · sessione {w.planDay}</span>}
            </span>
            <span className="entry-meta workout-meta">{meta.join(' · ')}</span>
          </span>
        </summary>
        <ul className="workout-exercises">
          {w.exercises.map((e, i) => (
            <li key={`${e.exerciseName}-${i}`}>
              <strong>{e.exerciseName}</strong>
              <span>{e.sets.map(formatSet).join(', ')}</span>
            </li>
          ))}
        </ul>
      </details>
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
        aria-label={confirm ? `Conferma: elimina ${w.title}` : `Elimina ${w.title}`}
      >
        <Trash2 size={14} /> {confirm ? 'Conferma' : ''}
      </button>
    </li>
  );
}

// --------------------------------------------------------------------------------- progressi

const DAY_MS = 24 * 60 * 60 * 1000;

function ProgressCard({ session, used, onUnauthorized }: { session: Session; used: UsedExercise[]; onUnauthorized: () => void }) {
  const [selected, setSelected] = useState('');
  const [progress, setProgress] = useState<Progress | null>(null);
  const current = used.find(u => u.id === selected) ?? used[0];

  useEffect(() => {
    if (!current) {
      setProgress(null);
      return;
    }
    let cancelled = false;
    fetchProgress(session.token, current.id)
      .then(p => !cancelled && setProgress(p))
      .catch(err => {
        if (statusOf(err) === 401) onUnauthorized();
      });
    return () => {
      cancelled = true;
    };
  }, [session.token, current, onUnauthorized]);

  const series = useMemo(() => (progress ? seriesOf(progress) : null), [progress]);

  return (
    <section className="card" aria-labelledby="progress-title">
      <div className="card-head">
        <h3 id="progress-title">
          <TrendingUp size={18} aria-hidden="true" /> Progressi
        </h3>
      </div>
      {used.length === 0 ? (
        <p className="muted">Registra qualche allenamento: qui vedrai come migliorano carichi, ripetizioni e tempi.</p>
      ) : (
        <>
          <label htmlFor="progress-exercise" className="sr-only">
            Esercizio
          </label>
          <select id="progress-exercise" value={current?.id ?? ''} onChange={e => setSelected(e.target.value)}>
            {used.map(u => (
              <option key={u.id} value={u.id}>
                {u.exerciseName} ({u.sessions})
              </option>
            ))}
          </select>
          {series && progress?.id === current?.id && (
            <>
              <p className="muted">{series.caption}</p>
              {series.points.length >= 2 ? (
                <WeightChart
                  points={series.points}
                  from={series.points[0].at - DAY_MS}
                  to={series.points.at(-1)!.at + DAY_MS}
                  unit={series.unit}
                  label={`${series.label} di ${progress.exerciseName}`}
                  countNoun="sessioni"
                />
              ) : (
                <p className="muted">Ancora una sessione e vedrai la linea dei progressi.</p>
              )}
            </>
          )}
        </>
      )}
    </section>
  );
}

/** Cosa mostrare per tipo di esercizio: massimale stimato, ripetizioni, distanza o durata. */
function seriesOf(p: Progress) {
  const at = (date: string) => new Date(`${date}T12:00:00`).getTime();
  const last = p.points.at(-1)!;
  const withOneRm = p.points.filter(x => x.estimatedOneRepMaxKg !== null);
  if (withOneRm.length > 0) {
    return {
      points: withOneRm.map(x => ({ at: at(x.date), value: x.estimatedOneRepMaxKg! })),
      unit: 'kg',
      label: 'Massimale stimato',
      caption: `Massimale stimato (formula di Epley) sulla serie migliore. Ultima volta: ${last.bestWeightKg !== null ? `${fmt1(last.bestWeightKg)} kg × ${last.bestReps}` : '—'}.`,
    };
  }
  const withDistance = p.points.filter(x => x.distanceKm !== null);
  if (withDistance.length > 0) {
    return {
      points: withDistance.map(x => ({ at: at(x.date), value: x.distanceKm! })),
      unit: 'km',
      label: 'Distanza',
      caption: 'Distanza totale per sessione.',
    };
  }
  const withTime = p.points.filter(x => x.durationSec !== null);
  if (withTime.length > 0) {
    const minutes = withTime.some(x => x.durationSec! >= 300);
    return {
      points: withTime.map(x => ({ at: at(x.date), value: minutes ? Math.round(x.durationSec! / 6) / 10 : x.durationSec! })),
      unit: minutes ? 'min' : 's',
      label: 'Durata',
      caption: 'Durata totale per sessione.',
    };
  }
  return {
    points: p.points.filter(x => x.bestReps !== null).map(x => ({ at: at(x.date), value: x.bestReps! })),
    unit: 'rip.',
    label: 'Ripetizioni',
    caption: 'Ripetizioni della serie migliore.',
  };
}

function WeeksCard({ summary }: { summary: Summary | null }) {
  if (!summary) return null;
  const target = summary.targetPerWeek;
  return (
    <section className="card week" aria-labelledby="weeks-title">
      <div className="card-head">
        <h3 id="weeks-title">Ultime 8 settimane</h3>
        {target !== null && <span className="card-sub">obiettivo {target} a settimana</span>}
      </div>
      <div className="table-wrap">
        <table>
          <thead>
            <tr>
              <th scope="col">Settimana</th>
              <th scope="col" className="num">Allenamenti</th>
              <th scope="col" className="num">Volume</th>
            </tr>
          </thead>
          <tbody>
            {[...summary.weeks].reverse().map(w => (
              <tr key={w.weekStart}>
                <th scope="row">dal {shortDate(w.weekStart)}</th>
                <td className="num">
                  {w.sessions}
                  {target !== null && <span className="unit"> / {target}</span>}
                </td>
                <td className="num">{w.volumeKg > 0 ? `${fmt(w.volumeKg)} kg` : <span className="empty">—</span>}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </section>
  );
}
