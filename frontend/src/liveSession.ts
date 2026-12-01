import { api } from './auth';
import { isoDate } from './nutrition';
import { formatSet, type ExerciseType, type SetInput, type SetValues, type WorkoutInput } from './training';

// -------------------------------------------------------------------------------- API

export type Suggestion = { weightKg: number | null; reps: number | null; durationSec: number | null; text: string };
export type PrepExercise = {
  exerciseKey: string | null;
  name: string;
  type: ExerciseType | null;
  sets: number;
  reps: string;
  restSec: number;
  notes: string | null;
  last: { date: string; sets: SetValues[] } | null;
  suggestion: Suggestion | null;
};
export type SessionPrep = { planId: string; day: number; name: string; sessionType: string | null; minutes: number | null; exercises: PrepExercise[] };

export async function fetchSessionPrep(token: string, planId: string, day: number): Promise<SessionPrep> {
  const { data } = await api.get<SessionPrep>(`/training/plan/sessions/${day}`, {
    headers: { Authorization: `Bearer ${token}` },
    params: { planId },
  });
  return data;
}

// -------------------------------------------------------------------------------- stato della sessione

/** kind: carico e ripetizioni, solo ripetizioni, secondi (plank), oppure minuti e km (cardio). */
export type SetKind = 'weight' | 'reps' | 'seconds' | 'cardio';
export type LiveSet = { kg: string; reps: string; seconds: string; minutes: string; km: string; done: boolean };
export type LiveExercise = {
  key: string | null;
  name: string;
  kind: SetKind;
  restSec: number;
  plannedReps: string;
  notes: string | null;
  lastText: string | null;
  suggestion: string | null;
  sets: LiveSet[];
};
export type LiveSession = {
  version: 1;
  planId: string;
  day: number;
  title: string;
  startedAt: number;
  exercises: LiveExercise[];
  /** Fine del recupero in corso (epoch ms); i tempi si calcolano dagli istanti, non contando i secondi. */
  restEndsAt: number | null;
  restTotalSec: number;
};

const storageKey = (userId: string) => `formaai.live-session.${userId}`;

/** La sessione in corso resta sul dispositivo: bloccando lo schermo o ricaricando non si perde nulla. */
export function loadLiveSession(userId: string): LiveSession | null {
  try {
    const raw = localStorage.getItem(storageKey(userId));
    if (!raw) return null;
    const s = JSON.parse(raw) as LiveSession;
    // Sessioni dimenticate aperte da più di 12 ore non si riprendono.
    return s.version === 1 && Date.now() - s.startedAt < 12 * 3600_000 ? s : null;
  } catch {
    return null;
  }
}

export function saveLiveSession(userId: string, s: LiveSession) {
  try {
    localStorage.setItem(storageKey(userId), JSON.stringify(s));
  } catch {
    // Storage pieno o non disponibile: la sessione resta in memoria.
  }
}

export function clearLiveSession(userId: string) {
  try {
    localStorage.removeItem(storageKey(userId));
  } catch {
    // Ignora.
  }
}

const blank = (): LiveSet => ({ kg: '', reps: '', seconds: '', minutes: '', km: '', done: false });
const str = (v: number | null | undefined) => (v === null || v === undefined ? '' : String(v).replace('.', ','));

function kindOf(e: PrepExercise): SetKind {
  if (e.suggestion?.durationSec || /\d\s*s\b/.test(e.reps)) return 'seconds';
  if (e.type === 'CARDIO') return 'cardio';
  if (e.type === 'BODYWEIGHT' || e.type === null) {
    const loaded = e.last?.sets.some(s => (s.weightKg ?? 0) > 0) || (e.suggestion?.weightKg ?? 0) > 0;
    return loaded ? 'weight' : 'reps';
  }
  return 'weight';
}

/** "12 nov: 3 × 12 a 20 kg" oppure le serie una per una se diverse. */
export function lastTimeText(last: PrepExercise['last']): string | null {
  if (!last || last.sets.length === 0) return null;
  const date = new Date(`${last.date}T12:00:00`).toLocaleDateString('it-IT', { day: 'numeric', month: 'short' });
  const texts = last.sets.map(formatSet);
  const same = texts.every(t => t === texts[0]);
  return `${date}: ${same ? `${texts.length} × ${texts[0]}` : texts.join(', ')}`;
}

/** Sessione nuova dalla preparazione del server: serie già compilate con il suggerimento o l'ultima volta. */
export function startSession(prep: SessionPrep, now = Date.now()): LiveSession {
  return {
    version: 1,
    planId: prep.planId,
    day: prep.day,
    title: prep.name,
    startedAt: now,
    restEndsAt: null,
    restTotalSec: 0,
    exercises: prep.exercises.map(e => {
      const kind = kindOf(e);
      const lastTop = e.last?.sets.reduce<number | null>((m, s) => (s.weightKg !== null && (m === null || s.weightKg > m) ? s.weightKg : m), null);
      const low = /^(\d+)/.exec(e.reps)?.[1];
      const lastCardio = e.last?.sets[0];
      // "15-20 min": si parte dal limite basso.
      const planMinutes = /min/.test(e.reps) && low ? Number(low) : null;
      const set = (): LiveSet => ({
        ...blank(),
        kg: str(e.suggestion?.weightKg ?? lastTop),
        reps: str(e.suggestion?.reps ?? (kind === 'weight' || kind === 'reps' ? (low ? Number(low) : null) : null)),
        seconds: str(e.suggestion?.durationSec ?? (kind === 'seconds' && low ? Number(low) : null)),
        minutes: kind === 'cardio' ? str(lastCardio?.durationSec ? Math.round(lastCardio.durationSec / 60) : planMinutes) : '',
        km: kind === 'cardio' ? str(lastCardio?.distanceKm) : '',
      });
      return {
        key: e.exerciseKey,
        name: e.name,
        kind,
        restSec: e.restSec,
        plannedReps: e.reps,
        notes: e.notes,
        lastText: lastTimeText(e.last),
        suggestion: e.suggestion?.text ?? null,
        sets: Array.from({ length: Math.max(1, e.sets) }, set),
      };
    }),
  };
}

function num(text: string): number | null {
  const v = Number(text.replace(',', '.'));
  return text.trim() === '' || !Number.isFinite(v) ? null : v;
}

function toSetInput(e: LiveExercise, s: LiveSet): SetInput | null {
  const base = { exerciseKey: e.key, exerciseName: e.name };
  switch (e.kind) {
    case 'weight': {
      const reps = num(s.reps);
      const kg = num(s.kg);
      return reps && reps >= 1 ? { ...base, reps: Math.round(reps), weightKg: kg !== null && kg > 0 ? Math.round(kg * 10) / 10 : null } : null;
    }
    case 'reps': {
      const reps = num(s.reps);
      return reps && reps >= 1 ? { ...base, reps: Math.round(reps) } : null;
    }
    case 'seconds': {
      const sec = num(s.seconds);
      return sec && sec >= 1 ? { ...base, durationSec: Math.round(sec) } : null;
    }
    case 'cardio': {
      const min = num(s.minutes);
      const km = num(s.km);
      if (!(min && min > 0) && !(km && km > 0)) return null;
      return { ...base, durationSec: min ? Math.round(min * 60) : null, distanceKm: km ? Math.round(km * 100) / 100 : null };
    }
  }
}

/** Allenamento da salvare: le serie segnate come fatte (o, se nessuna, quelle compilate). */
export function toWorkoutInput(s: LiveSession, perceivedEffort: number | null, now = Date.now()): WorkoutInput {
  const pick = (onlyDone: boolean) => s.exercises.flatMap(e =>
    e.sets.filter(set => !onlyDone || set.done).map(set => toSetInput(e, set)).filter((x): x is SetInput => x !== null));
  const done = pick(true);
  return {
    performedOn: isoDate(new Date(now)),
    title: s.title,
    durationMin: Math.min(600, Math.max(1, Math.round((now - s.startedAt) / 60000))),
    perceivedEffort,
    planId: s.planId,
    planDay: s.day,
    sets: done.length > 0 ? done : pick(false),
  };
}

/** "1:05", "12:30", "1:02:03". */
export function clock(totalSec: number): string {
  const sec = Math.max(0, Math.round(totalSec));
  const h = Math.floor(sec / 3600);
  const m = Math.floor((sec % 3600) / 60);
  const s = sec % 60;
  const mm = h > 0 ? String(m).padStart(2, '0') : String(m);
  return `${h > 0 ? `${h}:` : ''}${mm}:${String(s).padStart(2, '0')}`;
}
