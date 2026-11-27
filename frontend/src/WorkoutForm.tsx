import React, { useId, useMemo, useRef, useState } from 'react';
import { Copy, Plus, Save, Search, Trash2, X } from 'lucide-react';
import { isoDate } from './nutrition';
import { usesSeconds, type Exercise, type ExerciseType, type PlanSession, type SetInput, type WorkoutInput } from './training';

type Props = {
  catalog: Exercise[];
  /** Sessione del piano da cui partire (esercizi e titolo già compilati). */
  fromPlan?: { planId: string; session: PlanSession } | null;
  onSubmit: (input: WorkoutInput) => Promise<void>;
  onCancel: () => void;
};

type SetRow = { uid: number; reps: string; kg: string; time: string; km: string };
type ExerciseRow = { uid: number; key: string | null; name: string; type: ExerciseType; group?: string; hint?: string; sets: SetRow[] };

let nextUid = 1;
const uid = () => nextUid++;
const emptySet = (): SetRow => ({ uid: uid(), reps: '', kg: '', time: '', km: '' });

function num(text: string): number | null {
  if (text.trim() === '') return null;
  const v = Number(text.replace(',', '.'));
  return Number.isFinite(v) ? v : NaN;
}

export function WorkoutForm({ catalog, fromPlan, onSubmit, onCancel }: Props) {
  const byKey = useMemo(() => new Map(catalog.map(e => [e.key, e])), [catalog]);
  const [date, setDate] = useState(isoDate(new Date()));
  const [title, setTitle] = useState(fromPlan?.session.name ?? '');
  const [duration, setDuration] = useState('');
  const [effort, setEffort] = useState('');
  const [exercises, setExercises] = useState<ExerciseRow[]>(() =>
    (fromPlan?.session.exercises ?? []).map(p => {
      const known = p.exerciseKey ? byKey.get(p.exerciseKey) : undefined;
      return {
        uid: uid(),
        key: known?.key ?? null,
        name: known?.name ?? p.name,
        type: known?.type ?? 'STRENGTH',
        group: known?.group,
        hint: p.reps,
        sets: Array.from({ length: Math.max(1, p.sets) }, emptySet),
      };
    }),
  );
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const id = useId();

  function addExercise(e: { key: string | null; name: string; type: ExerciseType; group?: string }) {
    setExercises(list => [...list, { uid: uid(), ...e, sets: [emptySet()] }]);
  }

  function updateSet(exUid: number, setUid: number, field: keyof Omit<SetRow, 'uid'>, value: string) {
    setExercises(list =>
      list.map(e => (e.uid !== exUid ? e : { ...e, sets: e.sets.map(s => (s.uid === setUid ? { ...s, [field]: value } : s)) })),
    );
  }

  function addSet(exUid: number) {
    // La nuova serie copia la precedente: di solito si ripetono gli stessi valori.
    setExercises(list =>
      list.map(e => (e.uid !== exUid ? e : { ...e, sets: [...e.sets, { ...(e.sets.at(-1) ?? emptySet()), uid: uid() }] })),
    );
  }

  function removeSet(exUid: number, setUid: number) {
    setExercises(list =>
      list.map(e => (e.uid !== exUid ? e : { ...e, sets: e.sets.filter(s => s.uid !== setUid) })).filter(e => e.sets.length > 0),
    );
  }

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    const sets: SetInput[] = [];
    for (const ex of exercises) {
      for (const s of ex.sets) {
        const reps = num(s.reps);
        const kg = num(s.kg);
        const time = num(s.time);
        const km = num(s.km);
        if ([reps, kg, time, km].some(v => Number.isNaN(v) || (v !== null && v < 0))) {
          setError(`Controlla i valori di ${ex.name}: devono essere numeri positivi.`);
          return;
        }
        const seconds = time === null ? null : Math.round(usesSeconds(ex) ? time : time * 60);
        if (reps === null && !seconds && km === null) continue; // serie vuota: ignorata
        sets.push({
          exerciseKey: ex.key,
          exerciseName: ex.name,
          reps: reps === null ? null : Math.round(reps),
          weightKg: kg === null ? null : Math.round(kg * 10) / 10,
          durationSec: seconds || null,
          distanceKm: km === null ? null : Math.round(km * 100) / 100,
        });
      }
    }
    if (!title.trim()) {
      setError('Dai un nome all\'allenamento (es. "Gambe" o "Corsa").');
      return;
    }
    if (sets.length === 0) {
      setError('Aggiungi almeno un esercizio con una serie compilata.');
      return;
    }
    const minutes = num(duration);
    if (Number.isNaN(minutes) || (minutes !== null && (minutes < 1 || minutes > 600))) {
      setError('La durata va da 1 a 600 minuti.');
      return;
    }
    setBusy(true);
    setError('');
    try {
      await onSubmit({
        performedOn: date,
        title: title.trim(),
        durationMin: minutes === null ? null : Math.round(minutes),
        perceivedEffort: effort ? Number(effort) : null,
        planId: fromPlan?.planId ?? null,
        planDay: fromPlan?.session.day ?? null,
        sets,
      });
    } catch (err) {
      setError(err instanceof Error && err.message ? err.message : 'Salvataggio non riuscito. Riprova.');
      setBusy(false);
    }
  }

  return (
    <form className="card workout-form" onSubmit={handleSubmit} aria-labelledby={`${id}-title`}>
      <div className="card-head">
        <h3 id={`${id}-title`}>{fromPlan ? `Sessione ${fromPlan.session.day} del piano` : 'Nuovo allenamento'}</h3>
        <button type="button" className="icon-close" onClick={onCancel} aria-label="Annulla">
          <X size={18} />
        </button>
      </div>

      <div className="field-row">
        <div>
          <label htmlFor={`${id}-name`}>Nome</label>
          <input id={`${id}-name`} value={title} maxLength={100} onChange={e => setTitle(e.target.value)} placeholder="Es. Gambe" required />
        </div>
        <div>
          <label htmlFor={`${id}-date`}>Data</label>
          <input id={`${id}-date`} type="date" value={date} max={isoDate(new Date())} onChange={e => setDate(e.target.value)} required />
        </div>
      </div>
      <div className="field-row">
        <div>
          <label htmlFor={`${id}-duration`}>Durata (min, facoltativa)</label>
          <input id={`${id}-duration`} type="number" inputMode="numeric" min={1} max={600} value={duration} onChange={e => setDuration(e.target.value)} />
        </div>
        <div>
          <label htmlFor={`${id}-effort`}>Fatica percepita</label>
          <select id={`${id}-effort`} value={effort} onChange={e => setEffort(e.target.value)}>
            <option value="">—</option>
            {Array.from({ length: 10 }, (_, i) => i + 1).map(n => (
              <option key={n} value={n}>
                {n} {n <= 3 ? '· leggera' : n <= 6 ? '· moderata' : n <= 8 ? '· impegnativa' : '· massimale'}
              </option>
            ))}
          </select>
        </div>
      </div>

      <div className="exercise-list">
        {exercises.map(ex => (
          <ExerciseEditor
            key={ex.uid}
            ex={ex}
            onChange={(setUid, field, value) => updateSet(ex.uid, setUid, field, value)}
            onAddSet={() => addSet(ex.uid)}
            onRemoveSet={setUid => removeSet(ex.uid, setUid)}
            onRemove={() => setExercises(list => list.filter(e => e.uid !== ex.uid))}
          />
        ))}
      </div>

      <ExercisePicker catalog={catalog} onPick={addExercise} />

      {error && (
        <div role="alert" className="status error">
          {error}
        </div>
      )}
      <button type="submit" className="primary compact" disabled={busy}>
        <Save size={17} /> {busy ? 'Salvo…' : 'Salva allenamento'}
      </button>
    </form>
  );
}

function ExerciseEditor({
  ex,
  onChange,
  onAddSet,
  onRemoveSet,
  onRemove,
}: {
  ex: ExerciseRow;
  onChange: (setUid: number, field: keyof Omit<SetRow, 'uid'>, value: string) => void;
  onAddSet: () => void;
  onRemoveSet: (setUid: number) => void;
  onRemove: () => void;
}) {
  const cardio = ex.type === 'CARDIO';
  const seconds = usesSeconds(ex);
  const columns = cardio
    ? [{ field: 'time' as const, label: seconds ? 'Secondi' : 'Minuti' }, ...(seconds ? [] : [{ field: 'km' as const, label: 'Km' }])]
    : [{ field: 'reps' as const, label: 'Ripetizioni' }, { field: 'kg' as const, label: ex.type === 'BODYWEIGHT' ? 'Kg extra' : 'Kg' }];

  return (
    <fieldset className="exercise-editor">
      <legend>
        {ex.name}
        {ex.hint && <span className="muted-note"> · obiettivo {ex.hint}</span>}
      </legend>
      <button type="button" className="delete-button exercise-remove" onClick={onRemove} aria-label={`Togli ${ex.name}`}>
        <Trash2 size={14} />
      </button>
      <table className="sets-table">
        <thead>
          <tr>
            <th scope="col">Serie</th>
            {columns.map(c => (
              <th key={c.field} scope="col" className="num">
                {c.label}
              </th>
            ))}
            <th scope="col">
              <span className="sr-only">Azioni</span>
            </th>
          </tr>
        </thead>
        <tbody>
          {ex.sets.map((s, i) => (
            <tr key={s.uid}>
              <th scope="row">{i + 1}</th>
              {columns.map(c => (
                <td key={c.field} className="num">
                  <input
                    aria-label={`${c.label} serie ${i + 1} di ${ex.name}`}
                    inputMode="decimal"
                    value={s[c.field]}
                    placeholder={c.field === 'reps' && ex.hint ? ex.hint : ''}
                    onChange={e => onChange(s.uid, c.field, e.target.value)}
                  />
                </td>
              ))}
              <td className="actions">
                <button type="button" className="delete-button" onClick={() => onRemoveSet(s.uid)} aria-label={`Togli serie ${i + 1} di ${ex.name}`}>
                  <X size={14} />
                </button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <button type="button" className="link-button" onClick={onAddSet}>
        <Copy size={14} /> Aggiungi serie
      </button>
    </fieldset>
  );
}

function ExercisePicker({ catalog, onPick }: { catalog: Exercise[]; onPick: (e: { key: string | null; name: string; type: ExerciseType; group?: string }) => void }) {
  const [query, setQuery] = useState('');
  const inputRef = useRef<HTMLInputElement>(null);
  const id = useId();
  const q = query.trim().toLowerCase();
  const results = q.length < 2 ? [] : catalog.filter(e => `${e.name} ${e.group}`.toLowerCase().includes(q)).slice(0, 8);
  const exact = catalog.some(e => e.name.toLowerCase() === q);

  function pick(e: { key: string | null; name: string; type: ExerciseType; group?: string }) {
    onPick(e);
    setQuery('');
    inputRef.current?.focus();
  }

  return (
    <div className="exercise-picker">
      <label htmlFor={id}>Aggiungi esercizio</label>
      <div className="search-field">
        <Search size={17} aria-hidden="true" />
        <input
          id={id}
          ref={inputRef}
          type="search"
          value={query}
          onChange={e => setQuery(e.target.value)}
          placeholder="Cerca: panca, squat, corsa, schiena…"
          autoComplete="off"
        />
      </div>
      {q.length >= 2 && (
        <ul className="picker-results">
          {results.map(e => (
            <li key={e.key}>
              <button type="button" className="food-option" onClick={() => pick(e)}>
                <span className="food-option-name">{e.name}</span>
                <span className="food-option-meta">{e.group}</span>
              </button>
            </li>
          ))}
          {!exact && (
            <li>
              <button type="button" className="food-option" onClick={() => pick({ key: null, name: query.trim(), type: 'STRENGTH' })}>
                <span className="food-option-name">
                  <Plus size={14} aria-hidden="true" /> Aggiungi «{query.trim()}»
                </span>
                <span className="food-option-meta">esercizio personalizzato</span>
              </button>
            </li>
          )}
        </ul>
      )}
    </div>
  );
}
