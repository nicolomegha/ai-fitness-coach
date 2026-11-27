import axios from 'axios';
import { api } from './auth';

/** Obiettivi giornalieri stimati dal profilo (GET /fitness/targets). */
export type Targets = {
  age: number;
  bmi: number;
  bmrKcal: number;
  activityFactor: number;
  tdeeKcal: number;
  /** Negativo = deficit, positivo = surplus, rispetto al fabbisogno. */
  adjustmentKcal: number;
  calories: number;
  proteinG: number;
  carbsG: number;
  fatG: number;
  fiberG: number;
  waterMl: number;
  trainingSessionsPerWeek: number;
  /** kg a settimana attesi seguendo le calorie (negativo = calo). */
  expectedWeeklyChangeKg: number;
  notes: string[];
  /** OBSERVED: fabbisogno ricavato da diario alimentare e andamento del peso. */
  tdeeSource: 'FORMULA' | 'OBSERVED';
  formulaTdeeKcal: number;
  /** Prima del limite del ±20% dalla formula; `null` senza dati sufficienti. */
  observedTdeeKcal: number | null;
  observedDays: number | null;
};

export type TargetsResult =
  | { status: 'ok'; targets: Targets }
  /** Manca il profilo. */
  | { status: 'no-profile' }
  /** Profilo creato prima che esistessero sesso e attività quotidiana. */
  | { status: 'incomplete' };

/** kcal per grammo. */
export const KCAL_PER_G = { protein: 4, carbs: 4, fat: 9 } as const;

export async function fetchTargets(token: string): Promise<TargetsResult> {
  try {
    const { data } = await api.get<Targets>('/fitness/targets', { headers: { Authorization: `Bearer ${token}` } });
    return { status: 'ok', targets: data };
  } catch (err) {
    if (axios.isAxiosError(err) && err.response?.status === 409) {
      const code = (err.response.data as { error?: string } | undefined)?.error;
      return code === 'PROFILE_INCOMPLETE' ? { status: 'incomplete' } : { status: 'no-profile' };
    }
    throw err;
  }
}

/** Ripartizione delle calorie fra i macronutrienti, in percentuale intera (somma 100). */
export function macroShares(t: Pick<Targets, 'proteinG' | 'carbsG' | 'fatG'>) {
  const kcal = {
    protein: t.proteinG * KCAL_PER_G.protein,
    carbs: t.carbsG * KCAL_PER_G.carbs,
    fat: t.fatG * KCAL_PER_G.fat,
  };
  const total = kcal.protein + kcal.carbs + kcal.fat;
  if (total === 0) return { protein: 0, carbs: 0, fat: 0 };
  const protein = Math.round((kcal.protein / total) * 100);
  const fat = Math.round((kcal.fat / total) * 100);
  return { protein, carbs: 100 - protein - fat, fat };
}

const nf = (digits = 0) => new Intl.NumberFormat('it-IT', { maximumFractionDigits: digits });

export function formatKcal(value: number) {
  return nf().format(value);
}

/** Variazione settimanale leggibile, es. "−0,4 kg a settimana" o "peso stabile". */
export function formatWeeklyChange(kg: number) {
  if (Math.abs(kg) < 0.05) return 'peso stabile';
  const sign = kg < 0 ? '−' : '+';
  return `${sign}${nf(1).format(Math.abs(kg))} kg a settimana`;
}

export function formatLiters(ml: number) {
  return `${nf(1).format(ml / 1000)} L`;
}
