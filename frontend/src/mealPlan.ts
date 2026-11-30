import axios from 'axios';
import { api } from './auth';
import type { Entry, Meal } from './nutrition';

export type PlanNutrients = { kcal: number; proteinG: number; carbsG: number; fatG: number; fiberG: number };
export type PlanFood = PlanNutrients & { name: string; grams: number };
export type PlanMeal = { meal: Meal; name: string; items: PlanFood[]; totals: PlanNutrients };
export type PlanDay = {
  day: number;
  label: string;
  training: boolean;
  targetKcal: number;
  targetProteinG: number;
  meals: PlanMeal[];
  totals: PlanNutrients;
};

export type MealPlan = {
  id: string;
  createdAt: string;
  source: 'AI' | 'RULES';
  model: string;
  content: { title: string; summary: string; days: PlanDay[]; tips: string[] };
};

/** `today`: giorno della settimana (1 = lunedì) secondo il server. */
export type MealPlanState = { plan: MealPlan | null; today: number };

function bearer(token: string) {
  return { headers: { Authorization: `Bearer ${token}` } };
}

export async function fetchMealPlan(token: string): Promise<MealPlanState> {
  const { data } = await api.get<MealPlanState>('/nutrition/plan', bearer(token));
  return data;
}

export async function generateMealPlan(token: string): Promise<MealPlanState> {
  // Con l'AI un menu di 7 giorni può richiedere fino a un minuto.
  const { data } = await api.post<MealPlanState>('/nutrition/plan', null, { ...bearer(token), timeout: 120_000 });
  return data;
}

/** Aggiunge al diario del giorno `eatenOn` gli alimenti del pasto `meal` (indice) del giorno `day`. */
export async function applyMeal(token: string, planId: string, day: number, meal: number, eatenOn: string): Promise<Entry[]> {
  const { data } = await api.post<Entry[]>('/nutrition/plan/apply', { planId, day, meal, eatenOn }, bearer(token));
  return data;
}

export function mealPlanErrorText(err: unknown): string {
  const status = axios.isAxiosError(err) ? err.response?.status : undefined;
  const data = axios.isAxiosError(err) ? (err.response?.data as { error?: string; retryAfterSeconds?: number } | undefined) : undefined;
  switch (data?.error) {
    case 'PROFILE_REQUIRED':
      return 'Compila prima il tuo profilo (icona in alto a destra): il menu si basa sui tuoi obiettivi.';
    case 'PROFILE_INCOMPLETE':
      return 'Nel profilo mancano sesso e attività quotidiana: servono per calcolare le calorie del menu.';
    case 'MEAL_PLAN_DAILY_LIMIT':
      return `Hai generato tutti i menu con l'AI di oggi. Riprova tra ${Math.max(1, Math.round((data.retryAfterSeconds ?? 3600) / 3600))} ore.`;
    case 'AI_RATE_LIMITED':
      return `L'AI è molto richiesta in questo momento. Riprova tra ${Math.max(1, data.retryAfterSeconds ?? 60)} secondi.`;
    case 'AI_UNAVAILABLE':
      return 'L\'AI non è riuscita a preparare il menu. Riprova tra poco.';
    case 'PLAN_NOT_FOUND':
      return 'Questo menu è stato sostituito da uno più recente: ricarica la pagina.';
    case 'FUTURE_DATE':
      return 'Non puoi aggiungere pasti a una data futura.';
    case 'INVALID_SWAP':
      return 'Questo alimento non è adatto alla tua dieta o alle esclusioni del profilo.';
    case 'FOOD_NOT_IN_PLAN':
      return "L'alimento non è più nel menu (forse è già stato sostituito).";
    default:
      return status === undefined ? 'Server non raggiungibile. Riprova tra poco.' : 'Qualcosa non ha funzionato. Riprova tra poco.';
  }
}

export type Alternative = { name: string; grams: number; kcal: number; proteinG: number; carbsG: number; fatG: number };

/** Alternative per l'alimento `item` del pasto `meal` (indici) del giorno `day`. */
export async function fetchAlternatives(token: string, day: number, meal: number, item: number): Promise<Alternative[]> {
  const { data } = await api.get<Alternative[]>('/nutrition/plan/alternatives', { ...bearer(token), params: { day, meal, item } });
  return data;
}

/**
 * Sostituisce `from` con `to`: `day` 1-7 o 0 per tutta la settimana, `meal` (BREAKFAST, LUNCH...) o `null` per
 * tutti i pasti. Restituisce il menu aggiornato.
 */
export async function swapFood(
  token: string,
  planId: string | null,
  from: string,
  to: string,
  day: number,
  meal: Meal | null,
): Promise<MealPlanState> {
  const { data } = await api.post<MealPlanState>('/nutrition/plan/swap', { planId, from, to, day, meal }, bearer(token));
  return data;
}

/** Evento della finestra: il menu è cambiato altrove (es. modifica confermata in chat). */
export const MEAL_PLAN_CHANGED = 'formaai:mealplan-changed';
