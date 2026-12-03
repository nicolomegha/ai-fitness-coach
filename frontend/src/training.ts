import axios from 'axios';
import { api } from './auth';

export type ExerciseType = 'STRENGTH' | 'BODYWEIGHT' | 'CARDIO';

export type Exercise = { key: string; name: string; group: string; type: ExerciseType };

export type SetInput = {
  exerciseKey?: string | null;
  exerciseName: string;
  reps?: number | null;
  weightKg?: number | null;
  durationSec?: number | null;
  distanceKm?: number | null;
};

export type WorkoutInput = {
  performedOn: string;
  title: string;
  durationMin?: number | null;
  perceivedEffort?: number | null;
  notes?: string | null;
  planId?: string | null;
  planDay?: number | null;
  sets: SetInput[];
};

export type SetValues = { reps: number | null; weightKg: number | null; durationSec: number | null; distanceKm: number | null };

export type Workout = {
  id: string;
  performedOn: string;
  title: string;
  durationMin: number | null;
  perceivedEffort: number | null;
  notes: string | null;
  planId: string | null;
  planDay: number | null;
  createdAt: string;
  exercises: { exerciseKey: string | null; exerciseName: string; sets: SetValues[] }[];
  totalSets: number;
  volumeKg: number;
};

export type Summary = {
  weeks: { weekStart: string; sessions: number; minutes: number; volumeKg: number }[];
  targetPerWeek: number | null;
};

export type UsedExercise = { id: string; exerciseKey: string | null; exerciseName: string; type: ExerciseType; lastDate: string; sessions: number };

export type ProgressPoint = {
  date: string;
  bestWeightKg: number | null;
  bestReps: number | null;
  estimatedOneRepMaxKg: number | null;
  volumeKg: number;
  totalReps: number;
  durationSec: number | null;
  distanceKm: number | null;
};

export type Progress = { id: string; exerciseName: string; type: ExerciseType; points: ProgressPoint[] };

export type PlanExercise = { exerciseKey: string | null; name: string; sets: number; reps: string; restSec: number; notes: string | null };
/** type e minutes mancano nei piani creati prima delle preferenze di allenamento. */
export type PlanSession = {
  day: number;
  name: string;
  focus: string;
  exercises: PlanExercise[];
  type?: ActivityType | null;
  minutes?: number | null;
};

export type ActivityType =
  | 'GYM' | 'BODYWEIGHT' | 'HIIT' | 'RUNNING' | 'CYCLING' | 'SWIMMING'
  | 'WALKING' | 'YOGA' | 'PILATES' | 'MOBILITY' | 'OTHER';
export type Equipment = 'GYM' | 'DUMBBELLS' | 'KETTLEBELL' | 'BANDS' | 'BAR' | 'BIKE' | 'POOL';

/** Tipi di allenamento tra cui scegliere; requires: serve almeno una di queste attrezzature. */
export const ACTIVITIES: { type: ActivityType; label: string; hint: string; requires?: Equipment[] }[] = [
  { type: 'GYM', label: 'Palestra con pesi', hint: 'Bilanciere, macchine, manubri', requires: ['GYM'] },
  { type: 'BODYWEIGHT', label: 'Corpo libero', hint: 'Piegamenti, squat, trazioni: a casa o al parco' },
  { type: 'HIIT', label: 'Circuiti e HIIT', hint: 'Esercizi a tempo ad alta intensità' },
  { type: 'RUNNING', label: 'Corsa', hint: 'Fondo, ripetute, lunghi' },
  { type: 'CYCLING', label: 'Ciclismo', hint: 'Bici su strada o cyclette', requires: ['BIKE', 'GYM'] },
  { type: 'SWIMMING', label: 'Nuoto', hint: 'Tecnica e resistenza in vasca', requires: ['POOL'] },
  { type: 'WALKING', label: 'Camminata e trekking', hint: 'Basso impatto, all\x27aperto' },
  { type: 'YOGA', label: 'Yoga', hint: 'Flussi, posizioni, respirazione' },
  { type: 'PILATES', label: 'Pilates', hint: 'Core, postura, controllo' },
  { type: 'MOBILITY', label: 'Mobilità e stretching', hint: 'Articolazioni e flessibilità' },
  { type: 'OTHER', label: 'Altro', hint: 'Boxe, tennis, arrampicata, danza…' },
];

export const EQUIPMENT: { value: Equipment; label: string }[] = [
  { value: 'GYM', label: 'Palestra attrezzata' },
  { value: 'DUMBBELLS', label: 'Manubri' },
  { value: 'KETTLEBELL', label: 'Kettlebell' },
  { value: 'BANDS', label: 'Elastici' },
  { value: 'BAR', label: 'Sbarra per trazioni' },
  { value: 'BIKE', label: 'Bici o cyclette' },
  { value: 'POOL', label: 'Piscina' },
];

export const SESSION_MINUTES = [20, 30, 45, 60, 90] as const;

export type TrainingPreferences = {
  activities: { type: ActivityType; days: number }[];
  otherActivity: string | null;
  equipment: Equipment[];
  sessionMinutes: number;
  /** false: valori predefiniti, l'utente non ha ancora scelto */
  saved: boolean;
};

export function activityLabel(type: ActivityType | null | undefined, other?: string | null): string {
  if (type === 'OTHER' && other) return other;
  return ACTIVITIES.find(a => a.type === type)?.label ?? 'Allenamento';
}

/** Il tipo si può fare con l'attrezzatura scelta? */
export function possibleWith(type: ActivityType, equipment: Equipment[]): boolean {
  const req = ACTIVITIES.find(a => a.type === type)?.requires;
  return !req || req.some(r => equipment.includes(r));
}
export type Plan = {
  id: string;
  createdAt: string;
  /** IMPORT: scheda caricata dall'utente (es. quella della sua palestra). */
  source: 'AI' | 'RULES' | 'IMPORT';
  model: string;
  content: { title: string; summary: string; sessions: PlanSession[]; tips: string[] };
};

export type PlanState = {
  plan: Plan | null;
  weekStart: string;
  weekEnd: string;
  sessionsThisWeek: number;
  targetPerWeek: number | null;
  completedPlanDays: number[];
};

function bearer(token: string) {
  return { headers: { Authorization: `Bearer ${token}` } };
}

export async function fetchExercises(token: string): Promise<Exercise[]> {
  const { data } = await api.get<Exercise[]>('/training/exercises', bearer(token));
  return data;
}

export async function fetchWorkouts(token: string, from: string, to: string): Promise<Workout[]> {
  const { data } = await api.get<Workout[]>('/training/workouts', { ...bearer(token), params: { from, to } });
  return data;
}

export async function createWorkout(token: string, input: WorkoutInput): Promise<Workout> {
  const { data } = await api.post<Workout>('/training/workouts', input, bearer(token));
  return data;
}

export async function deleteWorkout(token: string, id: string): Promise<void> {
  await api.delete(`/training/workouts/${id}`, bearer(token));
}

export async function fetchSummary(token: string, weeks = 8): Promise<Summary> {
  const { data } = await api.get<Summary>('/training/summary', { ...bearer(token), params: { weeks } });
  return data;
}

export async function fetchUsedExercises(token: string): Promise<UsedExercise[]> {
  const { data } = await api.get<UsedExercise[]>('/training/exercises/used', bearer(token));
  return data;
}

export async function fetchProgress(token: string, exercise: string): Promise<Progress> {
  const { data } = await api.get<Progress>('/training/progress', { ...bearer(token), params: { exercise } });
  return data;
}

export async function fetchPlan(token: string): Promise<PlanState> {
  const { data } = await api.get<PlanState>('/training/plan', bearer(token));
  return data;
}

export async function generatePlan(token: string): Promise<PlanState> {
  // Con l'AI la generazione può richiedere qualche decina di secondi.
  const { data } = await api.post<PlanState>('/training/plan', null, { ...bearer(token), timeout: 90_000 });
  return data;
}

export type PlanContent = Plan['content'];

/** L'AI trascrive la scheda da una foto JPEG (base64) o da un testo: restituisce una bozza da controllare, non salvata. */
export async function readPlanImport(token: string, input: { image?: string; text?: string }): Promise<{ draft: PlanContent; remainingToday: number }> {
  const { data } = await api.post<{ draft: PlanContent; remainingToday: number }>('/training/plan/import/read', input, { ...bearer(token), timeout: 90_000 });
  return data;
}

/** Salva la scheda controllata come piano attivo. */
export async function saveImportedPlan(token: string, content: PlanContent): Promise<PlanState> {
  const { data } = await api.post<PlanState>('/training/plan/import', content, bearer(token));
  return data;
}

export async function fetchPreferences(token: string): Promise<TrainingPreferences> {
  const { data } = await api.get<TrainingPreferences>('/training/preferences', bearer(token));
  return data;
}

export async function savePreferences(token: string, prefs: Omit<TrainingPreferences, 'saved'>): Promise<TrainingPreferences> {
  const { data } = await api.put<TrainingPreferences>('/training/preferences', prefs, bearer(token));
  return data;
}

export function errorCodeOf(err: unknown): { status?: number; code?: string; retryAfterSeconds?: number } {
  if (!axios.isAxiosError(err)) return {};
  const data = err.response?.data as { error?: string; retryAfterSeconds?: number } | undefined;
  return { status: err.response?.status, code: data?.error, retryAfterSeconds: data?.retryAfterSeconds };
}

export function trainingErrorText(err: unknown): string {
  const { status, code, retryAfterSeconds } = errorCodeOf(err);
  switch (code) {
    case 'INVALID_PREFERENCES':
      return 'Controlla le scelte: ogni tipo ha da 1 a 7 giorni, in tutto al massimo 7, e serve l\x27attrezzatura adatta (es. piscina per il nuoto).';
    case 'PROFILE_REQUIRED':
      return 'Compila prima il profilo: il piano si basa su obiettivo, esperienza e giorni di allenamento.';
    case 'NO_TRAINING_DAYS':
      return 'Nel profilo hai indicato 0 allenamenti a settimana: aggiornalo per ricevere un piano.';
    case 'PLAN_DAILY_LIMIT':
      return `Hai generato tutti i piani con l'AI di oggi. Riprova tra ${Math.max(1, Math.round((retryAfterSeconds ?? 3600) / 3600))} ore.`;
    case 'AI_RATE_LIMITED':
      return `L'AI è molto richiesta in questo momento. Riprova tra ${Math.max(1, retryAfterSeconds ?? 60)} secondi.`;
    case 'AI_UNAVAILABLE':
      return 'L\'AI non è riuscita a preparare il piano. Riprova tra poco.';
    case 'PLAN_IMPORT_EMPTY':
      return 'Non trovo una scheda di allenamento. Prova con una foto più nitida e dritta, oppure incolla il testo.';
    case 'IMPORT_DAILY_LIMIT':
      return `Hai letto tutte le schede con l'AI di oggi. Riprova tra ${Math.max(1, Math.round((retryAfterSeconds ?? 3600) / 3600))} ore, oppure scrivila a mano.`;
    case 'INVALID_IMAGE':
      return 'Non riesco ad aprire questa immagine. Prova con un\'altra foto o con uno screenshot.';
    case 'AI_NOT_CONFIGURED':
      return 'La lettura con l\'AI non è attiva su questo server: puoi scrivere la scheda a mano.';
    case 'FUTURE_DATE':
      return 'Non puoi registrare allenamenti in una data futura.';
    case 'INVALID_PLAN':
      return 'Il piano collegato non esiste più. Registra l\'allenamento senza collegarlo.';
    case 'UNKNOWN_EXERCISE':
      return 'Uno degli esercizi non è più nel catalogo. Toglilo e riprova.';
    default:
      return status === undefined ? 'Server non raggiungibile. Riprova tra poco.' : 'Qualcosa non ha funzionato. Riprova tra poco.';
  }
}

/** Serie in breve: "8 × 60 kg", "12 rip.", "25 min · 5 km", "45 s". */
export function formatSet(s: SetValues): string {
  const nf = new Intl.NumberFormat('it-IT', { maximumFractionDigits: 2 });
  const parts: string[] = [];
  if (s.reps !== null) parts.push(s.weightKg !== null ? `${s.reps} × ${nf.format(s.weightKg)} kg` : `${s.reps} rip.`);
  if (s.durationSec !== null) parts.push(s.durationSec < 120 ? `${s.durationSec} s` : `${nf.format(Math.round(s.durationSec / 6) / 10)} min`);
  if (s.distanceKm !== null) parts.push(`${nf.format(s.distanceKm)} km`);
  return parts.join(' · ');
}

/** Gli esercizi a tempo del core (plank) si misurano in secondi, il cardio in minuti. */
export function usesSeconds(e: { type: ExerciseType; group?: string }) {
  return e.type === 'CARDIO' && e.group === 'Core';
}
