import { api, statusOf } from './auth';

export const GOALS = [
  { value: 'WEIGHT_LOSS', label: 'Perdere peso' },
  { value: 'MAINTENANCE', label: 'Mantenermi' },
  { value: 'MUSCLE_GAIN', label: 'Aumentare massa' },
] as const;

export const LEVELS = [
  { value: 'BEGINNER', label: 'Principiante' },
  { value: 'INTERMEDIATE', label: 'Intermedio' },
  { value: 'ADVANCED', label: 'Avanzato' },
] as const;

export type Goal = (typeof GOALS)[number]['value'];
export type Level = (typeof LEVELS)[number]['value'];

/** Limiti identici alla validazione del backend (FitnessProfileRequest). */
export const LIMITS = {
  heightCm: { min: 50, max: 250 },
  weightKg: { min: 20, max: 500 },
  trainingDays: { min: 0, max: 7 },
  /** Età in anni compiuti (AgeBetween nel backend): l'app è per maggiorenni. */
  age: { min: 18, max: 120 },
} as const;

export type ProfileInput = {
  heightCm: number;
  weightKg: number;
  /** Formato ISO yyyy-mm-dd. */
  birthDate: string;
  fitnessGoal: Goal;
  experienceLevel: Level;
  trainingDaysPerWeek: number;
};

export type FitnessProfile = ProfileInput & {
  id: string;
  createdAt: string;
  updatedAt: string;
};

function bearer(token: string) {
  return { headers: { Authorization: `Bearer ${token}` } };
}

/** Restituisce il profilo, oppure `null` se l'utente non l'ha ancora compilato. */
export async function fetchProfile(token: string): Promise<FitnessProfile | null> {
  try {
    const { data } = await api.get<FitnessProfile>('/fitness/profile', bearer(token));
    return data;
  } catch (err) {
    if (statusOf(err) === 404) return null;
    throw err;
  }
}

export async function saveProfile(token: string, input: ProfileInput): Promise<FitnessProfile> {
  const { data } = await api.put<FitnessProfile>('/fitness/profile', input, bearer(token));
  return data;
}

export function labelOf(options: readonly { value: string; label: string }[], value: string): string {
  return options.find(o => o.value === value)?.label ?? value;
}

export function ageFrom(birthDate: string, today = new Date()): number {
  const [y, m, d] = birthDate.split('-').map(Number);
  let age = today.getFullYear() - y;
  const beforeBirthday = today.getMonth() + 1 < m || (today.getMonth() + 1 === m && today.getDate() < d);
  if (beforeBirthday) age -= 1;
  return age;
}

/** Data di oggi meno `years` anni, in formato yyyy-mm-dd nel fuso orario locale. */
export function yearsAgoIso(years: number): string {
  const now = new Date();
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${now.getFullYear() - years}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
}
