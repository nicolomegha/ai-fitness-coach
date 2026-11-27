import React, { useState } from 'react';
import { ArrowRight } from 'lucide-react';
import { statusOf } from './auth';
import { GOALS, LEVELS, LIMITS, ageFrom, yearsAgoIso, type Goal, type Level, type ProfileInput } from './profile';

type Props = {
  initial?: ProfileInput | null;
  onSubmit: (input: ProfileInput) => Promise<void>;
  onCancel?: () => void;
};

const DAYS = Array.from({ length: LIMITS.trainingDays.max + 1 }, (_, i) => i);

export function ProfileForm({ initial, onSubmit, onCancel }: Props) {
  const [height, setHeight] = useState(initial ? String(initial.heightCm) : '');
  const [weight, setWeight] = useState(initial ? String(initial.weightKg) : '');
  const [birthDate, setBirthDate] = useState(initial?.birthDate ?? '');
  const [goal, setGoal] = useState<Goal | ''>(initial?.fitnessGoal ?? '');
  const [level, setLevel] = useState<Level | ''>(initial?.experienceLevel ?? '');
  const [days, setDays] = useState<number | null>(initial?.trainingDaysPerWeek ?? null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    // Campi a scelta: il browser non li valida da solo come i campi numerici.
    if (!goal || !level || days === null) {
      setError('Scegli obiettivo, livello e allenamenti a settimana.');
      return;
    }
    const age = ageFrom(birthDate);
    if (age < LIMITS.age.min) {
      setError(`Devi avere almeno ${LIMITS.age.min} anni per usare FormaAI.`);
      return;
    }
    if (age > LIMITS.age.max) {
      setError('Controlla la data di nascita: sembra troppo lontana nel tempo.');
      return;
    }
    setBusy(true);
    setError('');
    try {
      await onSubmit({
        heightCm: Number(height),
        weightKg: Number(weight.replace(',', '.')),
        birthDate,
        fitnessGoal: goal,
        experienceLevel: level,
        trainingDaysPerWeek: days,
      });
    } catch (err) {
      setError(
        statusOf(err) === 400
          ? 'Alcuni valori non sono validi. Controlla i campi e riprova.'
          : statusOf(err) === undefined
            ? 'Server non raggiungibile. Controlla che il backend sia avviato.'
            : 'Salvataggio non riuscito. Riprova tra poco.',
      );
      setBusy(false);
    }
  }

  return (
    <form onSubmit={handleSubmit} className="profile-form">
      <div className="field-row">
        <div>
          <label htmlFor="height">Altezza (cm)</label>
          <input
            id="height"
            type="number"
            inputMode="numeric"
            min={LIMITS.heightCm.min}
            max={LIMITS.heightCm.max}
            step={1}
            value={height}
            onChange={e => setHeight(e.target.value)}
            placeholder="175"
            required
          />
        </div>
        <div>
          <label htmlFor="weight">Peso (kg)</label>
          <input
            id="weight"
            type="number"
            inputMode="decimal"
            min={LIMITS.weightKg.min}
            max={LIMITS.weightKg.max}
            step={0.1}
            value={weight}
            onChange={e => setWeight(e.target.value)}
            placeholder="70,5"
            required
          />
        </div>
      </div>

      <label htmlFor="birthDate">Data di nascita</label>
      <input
        id="birthDate"
        type="date"
        min={yearsAgoIso(LIMITS.age.max)}
        max={yearsAgoIso(LIMITS.age.min)}
        aria-describedby="birthDate-hint"
        value={birthDate}
        onChange={e => setBirthDate(e.target.value)}
        required
      />
      <small id="birthDate-hint" className="hint">
        FormaAI è riservata ai maggiorenni.
      </small>

      <fieldset>
        <legend>Obiettivo</legend>
        <div className="choices">
          {GOALS.map(o => (
            <label key={o.value} className="choice">
              <input type="radio" name="goal" value={o.value} checked={goal === o.value} onChange={() => setGoal(o.value)} />
              <span>{o.label}</span>
            </label>
          ))}
        </div>
      </fieldset>

      <fieldset>
        <legend>Esperienza</legend>
        <div className="choices">
          {LEVELS.map(o => (
            <label key={o.value} className="choice">
              <input type="radio" name="level" value={o.value} checked={level === o.value} onChange={() => setLevel(o.value)} />
              <span>{o.label}</span>
            </label>
          ))}
        </div>
      </fieldset>

      <fieldset>
        <legend>Allenamenti a settimana</legend>
        <div className="choices days">
          {DAYS.map(n => (
            <label key={n} className="choice">
              <input type="radio" name="days" value={n} checked={days === n} onChange={() => setDays(n)} />
              <span>{n}</span>
            </label>
          ))}
        </div>
      </fieldset>

      {error && (
        <div role="alert" className="status error">
          {error}
        </div>
      )}

      <button type="submit" className="primary" disabled={busy}>
        {busy ? 'Salvataggio...' : initial ? 'Salva modifiche' : 'Salva profilo'}
        <ArrowRight size={18} />
      </button>
      {onCancel && (
        <button type="button" className="secondary compact" onClick={onCancel} disabled={busy}>
          Annulla
        </button>
      )}
    </form>
  );
}
