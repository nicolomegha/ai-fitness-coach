import { api } from './auth';

// -------------------------------------------------------------------------------- service worker

/** Evento globale: è attiva una nuova versione dell'app; la pagina aperta mostra ancora quella vecchia. */
export const UPDATE_READY = 'formaai:update-ready';

/** Registra il service worker (solo nella build di produzione: in sviluppo darebbe file vecchi in cache). */
export function registerServiceWorker() {
  if (!import.meta.env.PROD || !('serviceWorker' in navigator)) return;
  // Se la pagina era già gestita da un service worker, un cambio vuol dire nuova versione: si propone di ricaricare.
  const hadController = navigator.serviceWorker.controller !== null;
  navigator.serviceWorker.addEventListener('controllerchange', () => {
    if (hadController) window.dispatchEvent(new Event(UPDATE_READY));
  });
  window.addEventListener('load', () => {
    navigator.serviceWorker.register(`${import.meta.env.BASE_URL}sw.js`, { scope: import.meta.env.BASE_URL }).catch(() => {
      // Senza service worker l'app funziona lo stesso, solo senza offline e notifiche.
    });
  });
}

// -------------------------------------------------------------------------------- installazione

type InstallPromptEvent = Event & { prompt: () => Promise<void>; userChoice: Promise<{ outcome: 'accepted' | 'dismissed' }> };

let deferredPrompt: InstallPromptEvent | null = null;
const listeners = new Set<() => void>();

if (typeof window !== 'undefined') {
  // Chrome e Edge offrono l'installazione con questo evento; lo si tiene per il pulsante "Installa l'app".
  window.addEventListener('beforeinstallprompt', e => {
    e.preventDefault();
    deferredPrompt = e as InstallPromptEvent;
    listeners.forEach(l => l());
  });
  window.addEventListener('appinstalled', () => {
    deferredPrompt = null;
    listeners.forEach(l => l());
  });
}

export function onInstallChange(listener: () => void): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

export function canPromptInstall() {
  return deferredPrompt !== null;
}

export async function promptInstall(): Promise<boolean> {
  if (!deferredPrompt) return false;
  const prompt = deferredPrompt;
  await prompt.prompt();
  const { outcome } = await prompt.userChoice;
  deferredPrompt = null;
  listeners.forEach(l => l());
  return outcome === 'accepted';
}

/** L'app è aperta come app installata (non in una scheda del browser)? */
export function isStandalone(): boolean {
  return window.matchMedia?.('(display-mode: standalone)').matches || (navigator as { standalone?: boolean }).standalone === true;
}

/** iPhone e iPad: si installa da Safari con Condividi → Aggiungi alla schermata Home. */
export function isIos(): boolean {
  const ua = navigator.userAgent;
  return /iPad|iPhone|iPod/.test(ua) || (ua.includes('Macintosh') && navigator.maxTouchPoints > 1);
}

// -------------------------------------------------------------------------------- notifiche push

export type Reminders = {
  timezone: string;
  diaryEnabled: boolean;
  diaryTime: string;
  workoutEnabled: boolean;
  workoutDays: number[];
  workoutTime: string;
  weighEnabled: boolean;
  weighDay: number;
  weighTime: string;
  checkinEnabled?: boolean | null;
};

export type NotificationConfig = { available: boolean; publicKey: string | null; devices: number; reminders: Reminders };

const bearer = (token: string) => ({ headers: { Authorization: `Bearer ${token}` } });

export async function fetchNotificationConfig(token: string): Promise<NotificationConfig> {
  const { data } = await api.get<NotificationConfig>('/notifications', bearer(token));
  return data;
}

export async function saveReminders(token: string, reminders: Reminders): Promise<Reminders> {
  const { data } = await api.put<Reminders>('/notifications/reminders', reminders, bearer(token));
  return data;
}

export async function sendTestNotification(token: string): Promise<number> {
  const { data } = await api.post<{ sent: number }>('/notifications/test', null, bearer(token));
  return data.sent;
}

/** Le notifiche push sono possibili qui? (su iPhone solo con l'app installata) */
export function pushSupported(): boolean {
  return 'serviceWorker' in navigator && 'PushManager' in window && 'Notification' in window;
}

async function registration(): Promise<ServiceWorkerRegistration | null> {
  if (!pushSupported()) return null;
  return (await navigator.serviceWorker.getRegistration()) ?? null;
}

export async function currentSubscription(): Promise<PushSubscription | null> {
  const reg = await registration();
  return reg ? reg.pushManager.getSubscription() : null;
}

function keyBytes(base64url: string): Uint8Array {
  const b64 = base64url.replace(/-/g, '+').replace(/_/g, '/');
  const raw = atob(b64 + '='.repeat((4 - (b64.length % 4)) % 4));
  return Uint8Array.from(raw, c => c.charCodeAt(0));
}

/** Chiede il permesso, iscrive questo browser e lo comunica al server. */
export async function enablePush(token: string, publicKey: string): Promise<'enabled' | 'denied' | 'unsupported'> {
  const reg = await registration();
  if (!reg) return 'unsupported';
  const permission = await Notification.requestPermission();
  if (permission !== 'granted') return 'denied';
  const sub =
    (await reg.pushManager.getSubscription()) ??
    (await reg.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: keyBytes(publicKey) as BufferSource }));
  await api.post('/notifications/subscriptions', sub.toJSON(), bearer(token));
  return 'enabled';
}

/** Disattiva le notifiche su questo browser (anche uscendo dall'account, per non riceverle con un altro utente). */
export async function disablePush(token: string): Promise<void> {
  const sub = await currentSubscription().catch(() => null);
  if (!sub) return;
  try {
    await api.delete('/notifications/subscriptions', { ...bearer(token), data: { endpoint: sub.endpoint } });
  } catch {
    // Server irraggiungibile: l'iscrizione viene comunque tolta dal browser, il server la scarterà al primo invio.
  }
  await sub.unsubscribe().catch(() => undefined);
}
