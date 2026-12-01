import React, { useCallback, useEffect, useId, useState } from 'react';
import { BellRing, Download, Smartphone } from 'lucide-react';
import { authErrorOf, statusOf, waitText, type Session } from './auth';
import {
  canPromptInstall,
  currentSubscription,
  disablePush,
  enablePush,
  fetchNotificationConfig,
  isIos,
  isStandalone,
  onInstallChange,
  promptInstall,
  pushSupported,
  saveReminders,
  sendTestNotification,
  type NotificationConfig,
  type Reminders,
} from './pwa';

const WEEKDAYS = [
  { value: 1, short: 'Lun', label: 'lunedì' },
  { value: 2, short: 'Mar', label: 'martedì' },
  { value: 3, short: 'Mer', label: 'mercoledì' },
  { value: 4, short: 'Gio', label: 'giovedì' },
  { value: 5, short: 'Ven', label: 'venerdì' },
  { value: 6, short: 'Sab', label: 'sabato' },
  { value: 7, short: 'Dom', label: 'domenica' },
];

type Props = { session: Session; onUnauthorized: () => void };

/** Sezione "App e promemoria" del profilo: installazione sul telefono e notifiche. */
export function AppSection({ session, onUnauthorized }: Props) {
  return (
    <section className="card app-section" aria-labelledby="app-title">
      <div className="card-head">
        <h3 id="app-title"><Smartphone size={17} aria-hidden="true" /> App e promemoria</h3>
      </div>
      <InstallBlock />
      <NotificationsBlock session={session} onUnauthorized={onUnauthorized} />
    </section>
  );
}

function InstallBlock() {
  const [, refresh] = useState(0);
  useEffect(() => onInstallChange(() => refresh(n => n + 1)), []);

  if (isStandalone()) {
    return <p className="muted">FormaAI è installata su questo dispositivo.</p>;
  }
  if (canPromptInstall()) {
    return (
      <div className="install-block">
        <p className="muted">Aggiungi FormaAI alla schermata Home: si apre come un'app, anche senza connessione.</p>
        <button type="button" className="secondary compact" onClick={() => void promptInstall()}>
          <Download size={16} /> Installa l'app
        </button>
      </div>
    );
  }
  if (isIos()) {
    return (
      <p className="muted install-ios">
        Per installare FormaAI su iPhone: apri il sito in Safari, tocca <strong>Condividi</strong> e poi{' '}
        <strong>Aggiungi alla schermata Home</strong>. Serve anche per ricevere i promemoria.
      </p>
    );
  }
  return (
    <p className="muted">
      Puoi installare FormaAI dal menu del browser ("Installa app" o "Aggiungi alla schermata Home"), su telefono e computer.
    </p>
  );
}

function NotificationsBlock({ session, onUnauthorized }: Props) {
  const id = useId();
  const [config, setConfig] = useState<NotificationConfig | null>(null);
  const [reminders, setReminders] = useState<Reminders | null>(null);
  const [subscribed, setSubscribed] = useState(false);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<{ kind: 'info' | 'error'; text: string } | null>(null);

  const fail = useCallback(
    (err: unknown, fallback: string) => {
      const { status, code, retryAfterSeconds } = authErrorOf(err);
      if (status === 401) return onUnauthorized();
      setMessage({
        kind: 'error',
        text: code === 'TOO_MANY_ATTEMPTS' ? `Troppe prove: riprova ${waitText(retryAfterSeconds)}.`
          : code === 'NO_SUBSCRIPTION' ? 'Attiva prima le notifiche su questo dispositivo.'
            : code === 'INVALID_REMINDERS' ? 'Controlla orari e giorni dei promemoria.'
              : fallback,
      });
    },
    [onUnauthorized],
  );

  useEffect(() => {
    let cancelled = false;
    fetchNotificationConfig(session.token)
      .then(c => {
        if (cancelled) return;
        setConfig(c);
        setReminders({ ...c.reminders, timezone: Intl.DateTimeFormat().resolvedOptions().timeZone || c.reminders.timezone });
      })
      .catch(err => !cancelled && statusOf(err) === 401 && onUnauthorized());
    currentSubscription().then(s => !cancelled && setSubscribed(s !== null)).catch(() => undefined);
    return () => {
      cancelled = true;
    };
  }, [session.token, onUnauthorized]);

  if (!config || !reminders) return null;

  if (!config.available) {
    return <p className="muted-note">I promemoria non sono ancora attivi su questo server.</p>;
  }
  const supported = pushSupported();
  const denied = supported && Notification.permission === 'denied';

  async function toggleDevice() {
    setBusy(true);
    setMessage(null);
    try {
      if (subscribed) {
        await disablePush(session.token);
        setSubscribed(false);
        setMessage({ kind: 'info', text: 'Notifiche disattivate su questo dispositivo.' });
      } else {
        const result = await enablePush(session.token, config!.publicKey!);
        if (result === 'enabled') {
          setSubscribed(true);
          setMessage({ kind: 'info', text: 'Notifiche attive su questo dispositivo. Scegli qui sotto quali promemoria ricevere.' });
        } else if (result === 'denied') {
          setMessage({ kind: 'error', text: 'Permesso negato: puoi riattivarlo dalle impostazioni del browser per questo sito.' });
        } else {
          setMessage({ kind: 'error', text: 'Questo browser non supporta le notifiche.' });
        }
      }
    } catch (err) {
      fail(err, 'Non sono riuscito a cambiare le notifiche. Riprova.');
    } finally {
      setBusy(false);
    }
  }

  async function save(e: React.FormEvent) {
    e.preventDefault();
    setBusy(true);
    setMessage(null);
    try {
      setReminders(await saveReminders(session.token, reminders!));
      setMessage({ kind: 'info', text: 'Promemoria salvati.' });
    } catch (err) {
      fail(err, 'Non sono riuscito a salvare i promemoria.');
    } finally {
      setBusy(false);
    }
  }

  async function test() {
    setBusy(true);
    setMessage(null);
    try {
      const sent = await sendTestNotification(session.token);
      setMessage(sent > 0
        ? { kind: 'info', text: 'Notifica di prova inviata: dovrebbe arrivare tra pochi secondi.' }
        : { kind: 'error', text: 'La notifica non è partita: prova a disattivare e riattivare le notifiche.' });
    } catch (err) {
      fail(err, 'Non sono riuscito a inviare la notifica di prova.');
    } finally {
      setBusy(false);
    }
  }

  const set = (patch: Partial<Reminders>) => setReminders(r => ({ ...r!, ...patch }));
  const toggleDay = (d: number) =>
    set({ workoutDays: reminders.workoutDays.includes(d) ? reminders.workoutDays.filter(x => x !== d) : [...reminders.workoutDays, d].sort() });

  return (
    <div className="notifications-block">
      <h4><BellRing size={15} aria-hidden="true" /> Promemoria</h4>
      {!supported ? (
        <p className="muted-note">
          {isIos() && !isStandalone()
            ? 'Su iPhone le notifiche funzionano con FormaAI installata sulla schermata Home (iOS 16.4 o successivo).'
            : 'Questo browser non supporta le notifiche.'}
        </p>
      ) : denied ? (
        <p className="muted-note">Hai bloccato le notifiche per questo sito: riattivale dalle impostazioni del browser.</p>
      ) : (
        <div className="row-actions">
          <button type="button" className="secondary compact" onClick={() => void toggleDevice()} disabled={busy}>
            {subscribed ? 'Disattiva su questo dispositivo' : 'Attiva le notifiche su questo dispositivo'}
          </button>
          {subscribed && (
            <button type="button" className="link-button" onClick={() => void test()} disabled={busy}>
              Invia una notifica di prova
            </button>
          )}
        </div>
      )}

      <form className="reminders-form" onSubmit={save} aria-label="Promemoria">
        <p className="muted-note">Arrivano solo se servono: ad esempio il diario solo se oggi non hai registrato pasti.</p>
        <ReminderRow id={`${id}-diary`} label="Diario alimentare" hint="Se oggi non hai ancora registrato pasti"
          enabled={reminders.diaryEnabled} time={reminders.diaryTime}
          onToggle={v => set({ diaryEnabled: v })} onTime={v => set({ diaryTime: v })} />
        <ReminderRow id={`${id}-workout`} label="Allenamento" hint="Nei giorni scelti, se non hai registrato un allenamento"
          enabled={reminders.workoutEnabled} time={reminders.workoutTime}
          onToggle={v => set({ workoutEnabled: v })} onTime={v => set({ workoutTime: v })}>
          <div className="weekday-picks" role="group" aria-label="Giorni di allenamento">
            {WEEKDAYS.map(d => (
              <button key={d.value} type="button" aria-pressed={reminders.workoutDays.includes(d.value)}
                aria-label={d.label} onClick={() => toggleDay(d.value)}>
                {d.short}
              </button>
            ))}
          </div>
        </ReminderRow>
        <ReminderRow id={`${id}-weigh`} label="Pesata settimanale" hint="Se non ti pesi da almeno una settimana"
          enabled={reminders.weighEnabled} time={reminders.weighTime}
          onToggle={v => set({ weighEnabled: v })} onTime={v => set({ weighTime: v })}>
          <label className="sr-only" htmlFor={`${id}-weigh-day`}>Giorno della pesata</label>
          <select id={`${id}-weigh-day`} value={reminders.weighDay} onChange={e => set({ weighDay: Number(e.target.value) })}>
            {WEEKDAYS.map(d => <option key={d.value} value={d.value}>{d.label}</option>)}
          </select>
        </ReminderRow>
        <ReminderRow id={`${id}-checkin`} label="Check-in settimanale" hint="Il lunedì alle 9: il riepilogo della settimana è pronto"
          enabled={reminders.checkinEnabled === true} time="09:00" fixedTime
          onToggle={v => set({ checkinEnabled: v })} onTime={() => undefined} />
        <button type="submit" className="secondary compact"
          disabled={busy || (reminders.workoutEnabled && reminders.workoutDays.length === 0)}>
          Salva i promemoria
        </button>
        {!subscribed && supported && !denied && (
          <p className="muted-note">I promemoria arrivano sui dispositivi dove hai attivato le notifiche.</p>
        )}
      </form>
      {message && <div role={message.kind === 'error' ? 'alert' : 'status'} className={`status ${message.kind}`}>{message.text}</div>}
    </div>
  );
}

function ReminderRow({ id, label, hint, enabled, time, onToggle, onTime, children, fixedTime = false }: {
  id: string;
  label: string;
  hint: string;
  enabled: boolean;
  time: string;
  onToggle: (v: boolean) => void;
  onTime: (v: string) => void;
  children?: React.ReactNode;
  /** Orario non modificabile (es. check-in del lunedì alle 9). */
  fixedTime?: boolean;
}) {
  return (
    <div className={`reminder-row${enabled ? ' on' : ''}`}>
      <div className="consent-check">
        <input id={id} type="checkbox" role="switch" checked={enabled} onChange={e => onToggle(e.target.checked)}
          aria-describedby={`${id}-hint`} />
        <label htmlFor={id}>
          <span className="consent-label">{label}</span>
          <small id={`${id}-hint`}>{hint}</small>
        </label>
      </div>
      {enabled && !fixedTime && (
        <div className="reminder-when">
          {children}
          <label className="sr-only" htmlFor={`${id}-time`}>Orario di {label}</label>
          <input id={`${id}-time`} type="time" value={time} onChange={e => onTime(e.target.value)} required />
        </div>
      )}
    </div>
  );
}
