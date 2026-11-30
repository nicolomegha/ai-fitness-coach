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

export const SEXES = [
  { value: 'MALE', label: 'Uomo' },
  { value: 'FEMALE', label: 'Donna' },
] as const;

/** Attività quotidiana ESCLUSI gli allenamenti, che sono contati a parte. */
export const ACTIVITY_LEVELS = [
  { value: 'SEDENTARY', label: 'Sedentaria', hint: 'Lavoro da scrivania, pochi spostamenti a piedi' },
  { value: 'LIGHT', label: 'Leggera', hint: 'Spesso in piedi o a piedi, 5-8 mila passi' },
  { value: 'ACTIVE', label: 'Attiva', hint: 'Lavoro in movimento, oltre 8 mila passi' },
  { value: 'VERY_ACTIVE', label: 'Molto attiva', hint: 'Lavoro fisico pesante tutto il giorno' },
] as const;

export const DIET_TYPES = [
  { value: 'OMNIVORE', label: 'Onnivora' },
  { value: 'PESCATARIAN', label: 'Pescetariana' },
  { value: 'VEGETARIAN', label: 'Vegetariana' },
  { value: 'VEGAN', label: 'Vegana' },
] as const;

/** Alimenti da escludere dal menu consigliato (allergie, intolleranze o scelta). */
export const EXCLUSIONS = [
  { value: 'LACTOSE', label: 'Lattosio' },
  { value: 'GLUTEN', label: 'Glutine' },
  { value: 'NUTS', label: 'Frutta secca' },
  { value: 'EGGS', label: 'Uova' },
  { value: 'FISH', label: 'Pesce' },
  { value: 'SHELLFISH', label: 'Crostacei' },
  { value: 'SOY', label: 'Soia' },
] as const;

export const MEALS_PER_DAY = [3, 4, 5] as const;

export type DietType = (typeof DIET_TYPES)[number]['value'];
export type Exclusion = (typeof EXCLUSIONS)[number]['value'];
export type Goal = (typeof GOALS)[number]['value'];
export type Level = (typeof LEVELS)[number]['value'];
export type Sex = (typeof SEXES)[number]['value'];
export type ActivityLevel = (typeof ACTIVITY_LEVELS)[number]['value'];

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
  sex: Sex;
  activityLevel: ActivityLevel;
  /** Preferenze per il menu consigliato. */
  dietType: DietType;
  excludedFoods: Exclusion[];
  mealsPerDay: number;
};

/** Sesso e attività sono `null` nei profili creati prima che esistessero. */
export type FitnessProfile = Omit<ProfileInput, 'sex' | 'activityLevel'> & {
  sex: Sex | null;
  activityLevel: ActivityLevel | null;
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

/** Mancano i dati per calcolare gli obiettivi (profili creati prima di sesso e attività). */
export function isIncomplete(profile: FitnessProfile): boolean {
  return profile.sex === null || profile.activityLevel === null;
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
