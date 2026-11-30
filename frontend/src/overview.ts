import { api } from './auth';
import type { Totals } from './nutrition';
import type { Targets } from './targets';

export type OverviewDay = {
  date: string;
  /** `null` se quel giorno non ci sono pasti registrati. */
  kcal: number | null;
  proteinG: number | null;
  entries: number;
  workouts: number;
  minutes: number;
  weightKg: number | null;
};

export type Overview = {
  today: string;
  hasProfile: boolean;
  targets: Targets | null;
  todayNutrition: Totals;
  todayEntries: number;
  week: {
    weekStart: string;
    weekEnd: string;
    sessionsThisWeek: number;
    targetPerWeek: number | null;
    planSessions: number;
    completedPlanDays: number[];
    /** `null` senza piano o se le sessioni della settimana sono tutte fatte. */
    next: { planId: string; day: number; name: string; focus: string; exercises: number } | null;
  };
  weight: { latestKg: number; latestDate: string; change7dKg: number | null } | null;
  days: OverviewDay[];
  loggingStreak: number;
  coach: { summary: string; title: string | null; detail: string | null; createdAt: string } | null;
};

export async function fetchOverview(token: string): Promise<Overview> {
  const { data } = await api.get<Overview>('/overview', { headers: { Authorization: `Bearer ${token}` } });
  return data;
}

/** "lun 23" da yyyy-mm-dd. */
export function weekdayLabel(iso: string) {
  const d = new Date(`${iso}T12:00:00`);
  return `${d.toLocaleDateString('it-IT', { weekday: 'short' }).replace('.', '')} ${d.getDate()}`;
}
