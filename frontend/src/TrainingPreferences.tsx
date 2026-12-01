import React, { useId, useState } from 'react';
import { Minus, Plus, SlidersHorizontal } from 'lucide-react';
import { statusOf, type Session } from './auth';
import {
  ACTIVITIES,
  EQUIPMENT,
  SESSION_MINUTES,
  activityLabel,
  possibleWith,
  savePreferences,
  trainingErrorText,
  type ActivityType,
  type Equipment,
  type TrainingPreferences,
} from './training';

/** Riepilogo delle scelte: "Corsa ×2 · Corpo libero ×2 · 45 min · Manubri". */
export function PreferencesSummary({ prefs, onEdit }: { prefs: TrainingPreferences; onEdit: () => void }) {
  const equipment = prefs.equipment.length
    ? prefs.equipment.map(e => EQUIPMENT.find(x => x.value === e)?.label ?? e).join(', ')
    : 'Nessuna attrezzatura';
  return (
    <div className="prefs-summary" role="group" aria-label="Le tue scelte di allenamento">
      <ul>
        {prefs.activities.map(a => (
          <li key={a.type} className="prefs-chip">
            {activityLabel(a.type, prefs.otherActivity)} <strong>×{a.days}</strong>
          </li>
        ))}
        <li className="prefs-chip muted-chip">{prefs.sessionMinutes} min</li>
        <li className="prefs-chip muted-chip">{equipment}</li>
      </ul>
      <button type="button" className="link-button" onClick={onEdit}>
        <SlidersHorizontal size={14} /> Modifica scelte
      </button>
    </div>
  );
}

type Props = {
  session: Session;
  initial: TrainingPreferences;
  /** Dopo il salvataggio: il chiamante prepara il nuovo piano. */
  onSaved: (prefs: TrainingPreferences) => void;
  onCancel?: () => void;
  onUnauthorized: () => void;
};

/** Scelta dei tipi di allenamento (anche combinati), dei giorni per ciascuno, dell'attrezzatura e della durata. */
export function PreferencesForm({ session, initial, onSaved, onCancel, onUnauthorized }: Props) {
  const id = useId();
  const [days, setDays] = useState<Partial<Record<ActivityType, number>>>(
    () => Object.fromEntries(initial.activities.map(a => [a.type, a.days])),
  );
  const [other, setOther] = useState(initial.otherActivity ?? '');
  const [equipment, setEquipment] = useState<Equipment[]>(initial.equipment);
  const [minutes, setMinutes] = useState(initial.sessionMinutes);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  const selected = ACTIVITIES.filter(a => days[a.type] !== undefined);
  const total = selected.reduce((sum, a) => sum + (days[a.type] ?? 0), 0);
  const missing = selected.filter(a => !possibleWith(a.type, equipment));
  const otherMissing = days.OTHER !== undefined && other.trim() === '';
  const valid = selected.length > 0 && total <= 7 && missing.length === 0 && !otherMissing;

  function toggle(type: ActivityType) {
    setDays(d => {
      const next = { ...d };
      if (next[type] !== undefined) delete next[type];
      else next[type] = Math.max(1, Math.min(2, 7 - total)); // di solito 2 giorni, se c'è posto
      return next;
    });
  }

  function change(type: ActivityType, delta: number) {
    setDays(d => ({ ...d, [type]: Math.max(1, Math.min(7, (d[type] ?? 1) + delta)) }));
  }

  function toggleEquipment(value: Equipment) {
    setEquipment(list => (list.includes(value) ? list.filter(v => v !== value) : [...list, value]));
  }

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    if (!valid) return;
    setBusy(true);
    setError('');
    try {
      const saved = await savePreferences(session.token, {
        activities: selected.map(a => ({ type: a.type, days: days[a.type]! })),
        otherActivity: days.OTHER !== undefined ? other.trim() : null,
        equipment,
        sessionMinutes: minutes,
      });
      onSaved(saved);
    } catch (err) {
      if (statusOf(err) === 401) onUnauthorized();
      else setError(trainingErrorText(err));
      setBusy(false);
    }
  }

  return (
    <form className="prefs-form" onSubmit={submit} aria-label="Scelte di allenamento">
      <fieldset>
        <legend>Che allenamento vuoi fare?</legend>
        <p className="muted-note">Puoi combinarne più di uno: indica quanti giorni a settimana per ciascuno.</p>
        <div className="activity-grid">
          {ACTIVITIES.map(a => {
            const on = days[a.type] !== undefined;
            return (
              <div key={a.type} className={`activity-card${on ? ' on' : ''}`}>
                <label className="activity-pick">
                  <input type="checkbox" checked={on} onChange={() => toggle(a.type)} />
                  <span>
                    <strong>{a.label}</strong>
                    <small>{a.hint}</small>
                  </span>
                </label>
                {on && (
                  <div className="day-stepper" role="group" aria-label={`Giorni di ${a.label}`}>
                    <button type="button" onClick={() => change(a.type, -1)} disabled={(days[a.type] ?? 1) <= 1}
                      aria-label={`Un giorno in meno di ${a.label}`}>
                      <Minus size={14} />
                    </button>
                    <span aria-live="polite">
                      {days[a.type]} {days[a.type] === 1 ? 'giorno' : 'giorni'}
                    </span>
                    <button type="button" onClick={() => change(a.type, 1)} disabled={total >= 7}
                      aria-label={`Un giorno in più di ${a.label}`}>
                      <Plus size={14} />
                    </button>
                  </div>
                )}
              </div>
            );
          })}
        </div>
        {days.OTHER !== undefined && (
          <>
            <label htmlFor={`${id}-other`}>Quale attività?</label>
            <input id={`${id}-other`} value={other} maxLength={60} onChange={e => setOther(e.target.value)}
              placeholder="Es. boxe, tennis, arrampicata, danza" />
          </>
        )}
        <p className={`prefs-total${total > 7 ? ' over' : ''}`} aria-live="polite">
          Totale: <strong>{total}</strong> {total === 1 ? 'giorno' : 'giorni'} a settimana
          {total > 7 && ' — al massimo 7'}
        </p>
      </fieldset>

      <fieldset>
        <legend>Attrezzatura disponibile</legend>
        <p className="muted-note">Il piano userà solo esercizi possibili con quello che hai. Nessuna scelta = corpo libero.</p>
        <div className="equipment-list">
          {EQUIPMENT.map(e => (
            <label key={e.value} className="choice">
              <input type="checkbox" checked={equipment.includes(e.value)} onChange={() => toggleEquipment(e.value)} />
              <span>{e.label}</span>
            </label>
          ))}
        </div>
        {missing.map(a => (
          <p key={a.type} className="status error" role="alert">
            {a.label} richiede {a.requires!.map(r => EQUIPMENT.find(x => x.value === r)!.label.toLowerCase()).join(' o ')}:
            aggiungila all'attrezzatura o togli il tipo.
          </p>
        ))}
      </fieldset>

      <fieldset>
        <legend>Durata di ogni sessione</legend>
        <div className="choices duration-choices">
          {SESSION_MINUTES.map(m => (
            <label key={m} className="choice">
              <input type="radio" name={`${id}-minutes`} checked={minutes === m} onChange={() => setMinutes(m)} />
              <span>{m} min</span>
            </label>
          ))}
        </div>
      </fieldset>

      <p className="muted-note">Il totale dei giorni aggiorna anche i giorni di allenamento del tuo profilo.</p>
      <div className="row-actions">
        <button type="submit" className="secondary compact prefs-save" disabled={!valid || busy}>
          {busy ? 'Salvataggio…' : 'Salva e crea il piano'}
        </button>
        {onCancel && (
          <button type="button" className="link-button" onClick={onCancel}>
            Annulla
          </button>
        )}
      </div>
      {otherMissing && <p className="muted-note">Scrivi quale attività per "Altro".</p>}
      {error && <div role="alert" className="status error">{error}</div>}
    </form>
  );
}
