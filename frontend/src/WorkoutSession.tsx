import React, { useEffect, useRef, useState } from 'react';
import { Check, Plus, SkipForward, Timer, TrendingUp, X } from 'lucide-react';
import {
  clearLiveSession,
  clock,
  saveLiveSession,
  toWorkoutInput,
  type LiveExercise,
  type LiveSession,
  type LiveSet,
} from './liveSession';
import type { WorkoutInput } from './training';

type Props = {
  userId: string;
  initial: LiveSession;
  onFinish: (input: WorkoutInput) => Promise<void>;
  onCancel: () => void;
  /** Registrazione a posteriori con il modulo completo. */
  onManual: () => void;
};

/** Modalità allenamento: serie da spuntare, recupero automatico, tempo totale. */
export function WorkoutSession({ userId, initial, onFinish, onCancel, onManual }: Props) {
  const [s, setS] = useState<LiveSession>(initial);
  const [now, setNow] = useState(() => Date.now());
  const [finishing, setFinishing] = useState(false);
  const [confirmCancel, setConfirmCancel] = useState(false);
  const [effort, setEffort] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const alerted = useRef<number | null>(null);

  // Ogni modifica resta sul dispositivo.
  useEffect(() => saveLiveSession(userId, s), [userId, s]);

  // Orologio: i tempi si ricalcolano dagli istanti, quindi restano giusti anche con lo schermo spento.
  useEffect(() => {
    const t = setInterval(() => setNow(Date.now()), 250);
    return () => clearInterval(t);
  }, []);

  // Schermo acceso durante la sessione, dove il browser lo permette.
  useEffect(() => {
    let lock: { release: () => Promise<void> } | null = null;
    const nav = navigator as Navigator & { wakeLock?: { request: (t: 'screen') => Promise<{ release: () => Promise<void> }> } };
    const acquire = () => {
      if (document.visibilityState === 'visible') nav.wakeLock?.request('screen').then(l => (lock = l)).catch(() => undefined);
    };
    acquire();
    document.addEventListener('visibilitychange', acquire);
    return () => {
      document.removeEventListener('visibilitychange', acquire);
      void lock?.release().catch(() => undefined);
    };
  }, []);

  const restLeft = s.restEndsAt ? Math.ceil((s.restEndsAt - now) / 1000) : null;

  // Fine del recupero: vibrazione, suono e, a schermo nascosto, una notifica.
  useEffect(() => {
    if (s.restEndsAt === null || restLeft === null || restLeft > 0 || alerted.current === s.restEndsAt) return;
    alerted.current = s.restEndsAt;
    restFinished();
    setS(prev => ({ ...prev, restEndsAt: null }));
  }, [restLeft, s.restEndsAt]);

  function update(fn: (draft: LiveSession) => LiveSession) {
    setS(prev => fn(prev));
  }

  /** Il valore scritto passa anche alle serie successive non ancora fatte che erano vuote o uguali: un carico si scrive una volta. */
  function setField(ei: number, si: number, field: keyof Omit<LiveSet, 'done'>, value: string) {
    update(p => ({
      ...p,
      exercises: p.exercises.map((e, i) => {
        if (i !== ei) return e;
        const old = e.sets[si][field];
        return {
          ...e,
          sets: e.sets.map((x, j) =>
            j === si || (j > si && !x.done && (x[field] === '' || x[field] === old)) ? { ...x, [field]: value } : x),
        };
      }),
    }));
  }

  function toggleDone(ei: number, si: number) {
    update(p => {
      const ex = p.exercises[ei];
      const done = !ex.sets[si].done;
      const exercises = p.exercises.map((e, i) =>
        i !== ei ? e : { ...e, sets: e.sets.map((x, j) => (j !== si ? x : { ...x, done })) });
      const allDone = exercises.every(e => e.sets.every(x => x.done));
      // Serie fatta: parte il recupero previsto dal piano (non dopo l'ultima serie della sessione).
      const rest = done && ex.restSec > 0 && !allDone;
      return { ...p, exercises, restEndsAt: rest ? Date.now() + ex.restSec * 1000 : done ? null : p.restEndsAt, restTotalSec: rest ? ex.restSec : p.restTotalSec };
    });
  }

  function addSet(ei: number) {
    update(p => ({
      ...p,
      exercises: p.exercises.map((e, i) => (i !== ei ? e : { ...e, sets: [...e.sets, { ...e.sets[e.sets.length - 1], done: false }] })),
    }));
  }

  async function finish(e: React.FormEvent) {
    e.preventDefault();
    const input = toWorkoutInput(s, effort ? Number(effort) : null);
    if (input.sets.length === 0) {
      setError('Segna o compila almeno una serie prima di salvare.');
      return;
    }
    setBusy(true);
    setError('');
    try {
      await onFinish(input);
      clearLiveSession(userId);
    } catch (err) {
      setError(err instanceof Error && err.message ? err.message : 'Salvataggio non riuscito. Riprova: la sessione resta qui.');
      setBusy(false);
    }
  }

  const doneSets = s.exercises.reduce((n, e) => n + e.sets.filter(x => x.done).length, 0);
  const totalSets = s.exercises.reduce((n, e) => n + e.sets.length, 0);

  return (
    <section className="card live-session" aria-labelledby="live-title">
      <div className="live-head">
        <div>
          <span className="eyebrow">IN CORSO</span>
          <h3 id="live-title">{s.title}</h3>
          <p className="muted-note">
            <Timer size={13} aria-hidden="true" /> <span aria-label="Tempo trascorso">{clock((now - s.startedAt) / 1000)}</span> · {doneSets}/{totalSets} serie
          </p>
        </div>
        <button type="button" className="secondary compact live-finish" onClick={() => setFinishing(true)} disabled={finishing}>
          <Check size={16} /> Termina
        </button>
      </div>

      {restLeft !== null && restLeft > 0 && (
        <div className="rest-bar" role="timer" aria-label="Recupero" aria-live="off">
          <div className="rest-fill" style={{ width: `${Math.min(100, (restLeft / Math.max(1, s.restTotalSec)) * 100)}%` }} />
          <span className="rest-time">Recupero {clock(restLeft)}</span>
          <button type="button" onClick={() => update(p => ({ ...p, restEndsAt: (p.restEndsAt ?? Date.now()) + 30_000, restTotalSec: p.restTotalSec + 30 }))}>
            +30 s
          </button>
          <button type="button" onClick={() => update(p => ({ ...p, restEndsAt: null }))} aria-label="Salta il recupero">
            <SkipForward size={15} />
          </button>
        </div>
      )}

      {finishing && (
        <form className="live-finish-form" onSubmit={finish} aria-label="Fine allenamento">
          <label htmlFor="live-effort">Quanto è stato faticoso? (facoltativo)</label>
          <select id="live-effort" value={effort} onChange={e => setEffort(e.target.value)}>
            <option value="">—</option>
            {Array.from({ length: 10 }, (_, i) => i + 1).map(v => (
              <option key={v} value={v}>{v}{v === 1 ? ' · leggerissimo' : v === 10 ? ' · al massimo' : ''}</option>
            ))}
          </select>
          <div className="row-actions">
            <button type="submit" className="secondary compact live-finish" disabled={busy}>
              {busy ? 'Salvataggio…' : 'Salva allenamento'}
            </button>
            <button type="button" className="link-button" onClick={() => setFinishing(false)}>Continua ad allenarti</button>
          </div>
        </form>
      )}
      {error && <div role="alert" className="status error">{error}</div>}

      <ol className="live-exercises">
        {s.exercises.map((e, ei) => (
          <li key={`${e.name}-${ei}`} className={`live-exercise${e.sets.every(x => x.done) ? ' done' : ''}`}>
            <div className="live-ex-head">
              <h4>{e.name}</h4>
              <span className="muted-note">{e.sets.length} × {e.plannedReps}{e.restSec > 0 ? ` · recupero ${clock(e.restSec)}` : ''}</span>
            </div>
            {e.notes && <p className="plan-note">{e.notes}</p>}
            {e.lastText && <p className="live-last">La volta scorsa: {e.lastText}</p>}
            {e.suggestion && (
              <p className="live-suggestion"><TrendingUp size={14} aria-hidden="true" /> {e.suggestion}</p>
            )}
            <table className="live-sets">
              <thead>
                <tr>
                  <th scope="col">Serie</th>
                  {headers(e).map(h => <th key={h} scope="col">{h}</th>)}
                  <th scope="col"><span className="sr-only">Fatta</span></th>
                </tr>
              </thead>
              <tbody>
                {e.sets.map((set, si) => (
                  <tr key={si} className={set.done ? 'done' : undefined}>
                    <th scope="row">{si + 1}</th>
                    {fields(e).map(f => (
                      <td key={f.field}>
                        <input
                          inputMode="decimal"
                          value={set[f.field]}
                          onChange={ev => setField(ei, si, f.field, ev.target.value)}
                          aria-label={`${f.label} serie ${si + 1} di ${e.name}`}
                        />
                      </td>
                    ))}
                    <td>
                      <button
                        type="button"
                        className="set-check"
                        aria-pressed={set.done}
                        aria-label={`Serie ${si + 1} di ${e.name} fatta`}
                        onClick={() => toggleDone(ei, si)}
                      >
                        <Check size={16} />
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
            <button type="button" className="link-button" onClick={() => addSet(ei)}>
              <Plus size={14} /> Aggiungi serie
            </button>
          </li>
        ))}
      </ol>

      <div className="row-actions live-foot">
        <button type="button" className="link-button" onClick={onManual}>Preferisci inserire tutto a mano?</button>
        {confirmCancel ? (
          <span className="live-cancel">
            Le serie segnate andranno perse.{' '}
            <button type="button" className="link-button inline" onClick={() => { clearLiveSession(userId); onCancel(); }}>Annulla la sessione</button>
            {' · '}
            <button type="button" className="link-button inline" onClick={() => setConfirmCancel(false)}>No</button>
          </span>
        ) : (
          <button type="button" className="link-button" onClick={() => setConfirmCancel(true)}>
            <X size={14} /> Annulla sessione
          </button>
        )}
      </div>
    </section>
  );
}

function fields(e: LiveExercise): { field: keyof Omit<LiveSet, 'done'>; label: string }[] {
  switch (e.kind) {
    case 'weight':
      return [{ field: 'kg', label: 'Kg' }, { field: 'reps', label: 'Ripetizioni' }];
    case 'reps':
      return [{ field: 'reps', label: 'Ripetizioni' }];
    case 'seconds':
      return [{ field: 'seconds', label: 'Secondi' }];
    case 'cardio':
      return [{ field: 'minutes', label: 'Minuti' }, { field: 'km', label: 'Km' }];
  }
}

function headers(e: LiveExercise) {
  return fields(e).map(f => (f.field === 'reps' ? 'Rip.' : f.label));
}

/** Avviso di fine recupero: vibrazione, un breve suono e, se l'app non è in primo piano, una notifica. */
function restFinished() {
  navigator.vibrate?.([200, 100, 200]);
  try {
    const AudioCtx = window.AudioContext ?? (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
    if (AudioCtx) {
      const ctx = new AudioCtx();
      const osc = ctx.createOscillator();
      const gain = ctx.createGain();
      osc.frequency.value = 880;
      gain.gain.setValueAtTime(0.2, ctx.currentTime);
      gain.gain.exponentialRampToValueAtTime(0.001, ctx.currentTime + 0.6);
      osc.connect(gain).connect(ctx.destination);
      osc.start();
      osc.stop(ctx.currentTime + 0.6);
      osc.onended = () => void ctx.close();
    }
  } catch {
    // Audio non disponibile.
  }
  if (document.visibilityState === 'hidden' && 'Notification' in window && Notification.permission === 'granted') {
    void navigator.serviceWorker?.getRegistration().then(r => r?.showNotification('Recupero finito', {
      body: 'Pronto per la prossima serie.', tag: 'rest', icon: '/pwa-192x192.png', silent: false,
    }));
  }
}
