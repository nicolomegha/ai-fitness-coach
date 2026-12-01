import axios from 'axios';
import { api } from './auth';
import type { Targets } from './targets';

export const MEALS = [
  { value: 'BREAKFAST', label: 'Colazione' },
  { value: 'LUNCH', label: 'Pranzo' },
  { value: 'DINNER', label: 'Cena' },
  { value: 'SNACK', label: 'Spuntini' },
] as const;

export type Meal = (typeof MEALS)[number]['value'];
export type FoodSource = 'BASE' | 'OFF' | 'AI' | 'MANUAL';

export type Per100g = { kcal: number; proteinG: number; carbsG: number; fatG: number; fiberG: number | null };

export type FoodItem = {
  source: FoodSource;
  /** Codice a barre per Open Food Facts. */
  ref: string | null;
  name: string;
  brand: string | null;
  servingGrams: number | null;
  /** `null` finché non si chiedono i dettagli (`needsDetails`). */
  per100g: Per100g | null;
  needsDetails: boolean;
};

export type Nutrients = { kcal: number; proteinG: number; carbsG: number; fatG: number; fiberG: number | null };

export type EntryInput = Nutrients & {
  eatenOn: string;
  meal: Meal;
  name: string;
  brand?: string | null;
  grams?: number | null;
  source: FoodSource;
  sourceRef?: string | null;
};

export type Entry = EntryInput & { id: string; createdAt: string };

export type Totals = { kcal: number; proteinG: number; carbsG: number; fatG: number; fiberG: number };

export type Day = { date: string; entries: Entry[]; totals: Totals; targets: Targets | null };

export type History = {
  from: string;
  to: string;
  days: { date: string; entries: number; totals: Totals }[];
  averages: Totals | null;
  targets: Targets | null;
};

export type SearchResult = {
  base: FoodItem[];
  recent: FoodItem[];
  products: FoodItem[];
  productsUnavailable: boolean;
};

export type EstimatedItem = Nutrients & { name: string; grams: number | null };

export type ApiError = { status?: number; code?: string; retryAfterSeconds?: number };

function bearer(token: string) {
  return { headers: { Authorization: `Bearer ${token}` } };
}

export async function fetchDay(token: string, date: string): Promise<Day> {
  const { data } = await api.get<Day>('/nutrition/day', { ...bearer(token), params: { date } });
  return data;
}

export async function fetchHistory(token: string, days = 7): Promise<History> {
  const { data } = await api.get<History>('/nutrition/history', { ...bearer(token), params: { days } });
  return data;
}

export async function addEntry(token: string, input: EntryInput): Promise<Entry> {
  const { data } = await api.post<Entry>('/nutrition/entries', input, bearer(token));
  return data;
}

export async function deleteEntry(token: string, id: string): Promise<void> {
  await api.delete(`/nutrition/entries/${id}`, bearer(token));
}

export async function searchFoods(token: string, q: string, signal?: AbortSignal): Promise<SearchResult> {
  const { data } = await api.get<SearchResult>('/nutrition/foods/search', { ...bearer(token), params: { q }, signal });
  return data;
}

export async function fetchRecentFoods(token: string): Promise<FoodItem[]> {
  const { data } = await api.get<FoodItem[]>('/nutrition/foods/recent', bearer(token));
  return data;
}

/** Prodotto Open Food Facts con i valori per 100 g, oppure `null` se mancano i dati. */
export async function fetchProduct(token: string, code: string): Promise<FoodItem | null> {
  try {
    const { data } = await api.get<FoodItem>(`/nutrition/foods/products/${encodeURIComponent(code)}`, bearer(token));
    return data;
  } catch (err) {
    if (axios.isAxiosError(err) && err.response?.status === 404) return null;
    throw err;
  }
}

export async function estimateMeal(
  token: string,
  description: string,
): Promise<{ items: EstimatedItem[]; remainingToday: number }> {
  const { data } = await api.post('/nutrition/estimate', { description }, { ...bearer(token), timeout: 60_000 });
  return data;
}

/**
 * Foto del pasto pronta per l'invio: JPEG (il modello non legge bene altri formati), lato lungo al massimo 1280 px,
 * orientamento corretto. Restituisce il base64 senza prefisso.
 */
export async function photoToJpegBase64(file: Blob): Promise<string> {
  const bitmap = await createImageBitmap(file, { imageOrientation: 'from-image' });
  try {
    for (const [maxSide, quality] of [[1280, 0.82], [1024, 0.7], [800, 0.6]] as const) {
      const scale = Math.min(1, maxSide / Math.max(bitmap.width, bitmap.height));
      const canvas = document.createElement('canvas');
      canvas.width = Math.round(bitmap.width * scale);
      canvas.height = Math.round(bitmap.height * scale);
      canvas.getContext('2d')!.drawImage(bitmap, 0, 0, canvas.width, canvas.height);
      const blob = await new Promise<Blob | null>(resolve => canvas.toBlob(resolve, 'image/jpeg', quality));
      if (!blob) continue;
      const b64 = await blobToBase64(blob);
      if (b64.length <= 2_700_000) return b64;
    }
  } finally {
    bitmap.close();
  }
  throw new Error('Foto troppo grande');
}

function blobToBase64(blob: Blob): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result).replace(/^data:[^,]*,/, ''));
    reader.onerror = () => reject(reader.error);
    reader.readAsDataURL(blob);
  });
}

/** Stima dalla foto del piatto (la foto va a Groq e non viene salvata). */
export async function estimateMealPhoto(
  token: string,
  imageBase64: string,
  note: string,
): Promise<{ items: EstimatedItem[]; remainingToday: number }> {
  const { data } = await api.post('/nutrition/estimate/photo', { image: imageBase64, note: note.trim() || null },
    { ...bearer(token), timeout: 90_000 });
  return data;
}

export function apiErrorOf(err: unknown): ApiError {
  if (!axios.isAxiosError(err)) return {};
  const data = err.response?.data as { error?: string; retryAfterSeconds?: number } | undefined;
  return { status: err.response?.status, code: data?.error, retryAfterSeconds: data?.retryAfterSeconds };
}

/** Un decimale, come accetta il backend. */
export function round1(value: number) {
  return Math.round(value * 10) / 10;
}

/** Valori della porzione a partire da quelli per 100 g. */
export function forPortion(per100: Per100g, grams: number): Nutrients {
  const f = grams / 100;
  return {
    kcal: round1(per100.kcal * f),
    proteinG: round1(per100.proteinG * f),
    carbsG: round1(per100.carbsG * f),
    fatG: round1(per100.fatG * f),
    fiberG: per100.fiberG === null ? null : round1(per100.fiberG * f),
  };
}

export function sumNutrients(list: Nutrients[]): Totals {
  return list.reduce<Totals>(
    (t, n) => ({
      kcal: round1(t.kcal + n.kcal),
      proteinG: round1(t.proteinG + n.proteinG),
      carbsG: round1(t.carbsG + n.carbsG),
      fatG: round1(t.fatG + n.fatG),
      fiberG: round1(t.fiberG + (n.fiberG ?? 0)),
    }),
    { kcal: 0, proteinG: 0, carbsG: 0, fatG: 0, fiberG: 0 },
  );
}

/** Data locale in formato yyyy-mm-dd (non UTC: a mezzanotte cambierebbe giorno nel momento sbagliato). */
export function isoDate(d: Date) {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

export function addDays(iso: string, days: number) {
  const [y, m, d] = iso.split('-').map(Number);
  return isoDate(new Date(y, m - 1, d + days));
}

export function dayLabel(iso: string, today = isoDate(new Date())) {
  if (iso === today) return 'Oggi';
  if (iso === addDays(today, -1)) return 'Ieri';
  const [y, m, d] = iso.split('-').map(Number);
  return new Date(y, m - 1, d).toLocaleDateString('it-IT', { weekday: 'long', day: 'numeric', month: 'long' });
}

const nf = new Intl.NumberFormat('it-IT', { maximumFractionDigits: 0 });
const nf1 = new Intl.NumberFormat('it-IT', { maximumFractionDigits: 1 });

export function fmt(value: number) {
  return nf.format(value);
}

export function fmt1(value: number) {
  return nf1.format(value);
}

/** Testo d'errore per le richieste all'AI e a Open Food Facts. */
export function nutritionErrorText({ status, code, retryAfterSeconds }: ApiError): string {
  switch (code) {
    case 'INVALID_IMAGE':
      return 'La foto non è valida: riprova scattandola di nuovo o scegline un\'altra.';
    case 'AI_NOT_CONFIGURED':
      return 'La stima con l\'AI non è attiva su questo server (manca la chiave Groq). Usa la ricerca o l\'inserimento manuale.';
    case 'ESTIMATE_DAILY_LIMIT':
      return `Hai usato tutte le stime con l'AI di oggi. Riprova tra ${hours(retryAfterSeconds ?? 3600)}, intanto usa la ricerca.`;
    case 'AI_RATE_LIMITED':
      return `L'AI è molto richiesta in questo momento. Riprova tra ${Math.max(1, retryAfterSeconds ?? 60)} secondi.`;
    case 'AI_UNAVAILABLE':
      return 'L\'AI non è riuscita a stimare il pasto. Riprova o descrivilo in modo più semplice.';
    case 'FOODS_UNAVAILABLE':
      return 'Open Food Facts non risponde. Riprova tra poco o usa un alimento di base.';
    case 'FUTURE_DATE':
      return 'Non puoi registrare pasti in una data futura.';
    default:
      return status === undefined
        ? 'Server non raggiungibile. Controlla la connessione e riprova.'
        : 'Qualcosa non ha funzionato. Riprova tra poco.';
  }
}

function hours(seconds: number) {
  const h = Math.round(seconds / 3600);
  return h <= 1 ? `${Math.max(1, Math.round(seconds / 60))} minuti` : `${h} ore`;
}
