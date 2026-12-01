import { api } from './auth';

export type CheckIn = {
  weekStart: string;
  weekEnd: string;
  weight: { avgKg: number | null; previousAvgKg: number | null; changeKg: number | null; weighIns: number; expectedChangeKg: number | null };
  nutrition: {
    daysLogged: number;
    completeDays: number;
    avgKcal: number | null;
    avgProteinG: number | null;
    targetKcal: number;
    targetProteinG: number;
    daysOnTarget: number;
  };
  training: { sessions: number; target: number | null; minutes: number };
  targets: { calories: number; proteinG: number; tdeeSource: string; observedTdeeKcal: number | null; previousCalories: number | null };
  menuOutdated: boolean;
  highlights: string[];
  suggestions: string[];
};
export type CheckInResponse = { checkIn: CheckIn; seen: boolean; createdAt: string };

const bearer = (token: string) => ({ headers: { Authorization: `Bearer ${token}` } });

/** Check-in della settimana conclusa; null senza profilo completo. */
export async function fetchLatestCheckIn(token: string): Promise<CheckInResponse | null> {
  const res = await api.get<CheckInResponse>('/checkins/latest', bearer(token));
  return res.status === 204 ? null : res.data;
}

export async function markCheckInSeen(token: string, weekStart: string): Promise<void> {
  await api.post(`/checkins/${weekStart}/seen`, null, bearer(token));
}

// -------------------------------------------------------------------------------- lista della spesa

export type ShoppingItem = { name: string; grams: number; quantity: string };
export type ShoppingGroup = { category: string; items: ShoppingItem[] };
export type ShoppingList = { planId: string; days: number[]; groups: ShoppingGroup[] };

export async function fetchShoppingList(token: string, days: number[]): Promise<ShoppingList> {
  const { data } = await api.get<ShoppingList>('/nutrition/plan/shopping-list', {
    ...bearer(token),
    params: { days },
    paramsSerializer: { indexes: null }, // days=1&days=2
  });
  return data;
}

/** Testo da copiare o condividere (WhatsApp, note). */
export function shoppingText(list: ShoppingList, checked: Set<string>): string {
  const lines = ['Lista della spesa – FormaAI'];
  for (const g of list.groups) {
    const items = g.items.filter(i => !checked.has(i.name));
    if (items.length === 0) continue;
    lines.push('', g.category.toUpperCase(), ...items.map(i => `- ${i.name}: ${i.quantity}`));
  }
  return lines.join('\n');
}
