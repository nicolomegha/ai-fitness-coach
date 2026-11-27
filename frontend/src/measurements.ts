import { api } from './auth';

export type Measurement = {
  id: string;
  measuredAt: string;
  weightKg: number | null;
  waistCm: number | null;
  hipCm: number | null;
  chestCm: number | null;
  createdAt: string;
};

export type MeasurementInput = {
  /** ISO instant; assente = adesso (lo decide il server). */
  measuredAt?: string;
  weightKg?: number;
  waistCm?: number;
  hipCm?: number;
  chestCm?: number;
};

export type MetricTrend = {
  start: number;
  startAt: string;
  latest: number;
  latestAt: string;
  change: number;
  count: number;
};

export type Trend = {
  days: number;
  from: string;
  weightKg: MetricTrend | null;
  waistCm: MetricTrend | null;
  hipCm: MetricTrend | null;
  chestCm: MetricTrend | null;
};

export type MetricKey = 'weightKg' | 'waistCm' | 'hipCm' | 'chestCm';

export const METRICS: { key: MetricKey; label: string; unit: string; min: number; max: number }[] = [
  { key: 'weightKg', label: 'Peso', unit: 'kg', min: 20, max: 500 },
  { key: 'waistCm', label: 'Vita', unit: 'cm', min: 30, max: 300 },
  { key: 'hipCm', label: 'Fianchi', unit: 'cm', min: 30, max: 300 },
  { key: 'chestCm', label: 'Petto', unit: 'cm', min: 30, max: 300 },
];

export const PERIODS = [
  { days: 7, label: '7 giorni' },
  { days: 30, label: '30 giorni' },
  { days: 90, label: '90 giorni' },
  { days: 365, label: '1 anno' },
] as const;

function bearer(token: string) {
  return { headers: { Authorization: `Bearer ${token}` } };
}

export async function fetchMeasurements(token: string, limit = 365): Promise<Measurement[]> {
  const { data } = await api.get<Measurement[]>('/measurements', { ...bearer(token), params: { limit } });
  return data;
}

export async function fetchTrend(token: string, days: number): Promise<Trend> {
  const { data } = await api.get<Trend>('/measurements/trend', { ...bearer(token), params: { days } });
  return data;
}

export async function createMeasurement(token: string, input: MeasurementInput): Promise<Measurement> {
  const { data } = await api.post<Measurement>('/measurements', input, bearer(token));
  return data;
}

export async function deleteMeasurement(token: string, id: string): Promise<void> {
  await api.delete(`/measurements/${id}`, bearer(token));
}

const number1 = new Intl.NumberFormat('it-IT', { maximumFractionDigits: 1 });
const signed1 = new Intl.NumberFormat('it-IT', { maximumFractionDigits: 1, signDisplay: 'exceptZero' });

export function formatValue(value: number): string {
  return number1.format(value);
}

/** Variazione con segno: "−1,5", "+0,8", "0". */
export function formatChange(value: number): string {
  return signed1.format(value).replace('-', '−');
}

export function formatDay(iso: string): string {
  return new Date(iso).toLocaleDateString('it-IT', { day: 'numeric', month: 'short' });
}

export function formatFullDate(iso: string): string {
  return new Date(iso).toLocaleDateString('it-IT', { day: 'numeric', month: 'long', year: 'numeric' });
}
