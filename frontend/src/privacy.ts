import { api } from './auth';

export type ConsentType = 'HEALTH_DATA' | 'AI_PROCESSING';

export type ConsentChoice = {
  granted: boolean;
  /** La scelta riguarda l'informativa in vigore. */
  upToDate: boolean;
  version: string | null;
  at: string | null;
};

export type ConsentStatus = {
  currentVersion: string;
  healthData: ConsentChoice;
  ai: ConsentChoice;
};

/** Un consenso vale se l'ultima scelta è "sì" per l'informativa in vigore. */
export function isValid(c: ConsentChoice) {
  return c.granted && c.upToDate;
}

/** Evento globale: un consenso è cambiato (es. funzioni AI attivate dalla chat). */
export const CONSENTS_CHANGED = 'formaai:consents-changed';

const bearer = (token: string) => ({ headers: { Authorization: `Bearer ${token}` } });

export async function fetchConsents(token: string): Promise<ConsentStatus> {
  const { data } = await api.get<ConsentStatus>('/users/me/consents', bearer(token));
  return data;
}

export async function setConsent(token: string, type: ConsentType, granted: boolean): Promise<ConsentStatus> {
  const { data } = await api.post<ConsentStatus>('/users/me/consents', { type, granted }, bearer(token));
  window.dispatchEvent(new Event(CONSENTS_CHANGED));
  return data;
}

/** Scarica tutti i dati in un file JSON. */
export async function downloadMyData(token: string): Promise<void> {
  const res = await api.get<Blob>('/users/me/export', { ...bearer(token), responseType: 'blob' });
  const header = String(res.headers['content-disposition'] ?? '');
  const name = /filename="([^"]+)"/.exec(header)?.[1] ?? 'formaai-dati.json';
  const url = URL.createObjectURL(res.data);
  const link = document.createElement('a');
  link.href = url;
  link.download = name;
  document.body.appendChild(link);
  link.click();
  link.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

/** Elimina definitivamente account e dati; serve la password. */
export async function deleteAccount(token: string, password: string): Promise<void> {
  await api.delete('/users/me', { ...bearer(token), data: { password } });
}
