import { useCallback, useEffect, useState } from 'react';
import { CalendarDays, Dumbbell, Footprints, LogOut, Pencil, Ruler, Scale, Target, TrendingUp, UserRound } from 'lucide-react';
import { statusOf, type Session } from './auth';
import { ProfileForm } from './ProfileForm';
import {
  ACTIVITY_LEVELS,
  GOALS,
  LEVELS,
  SEXES,
  ageFrom,
  fetchProfile,
  isIncomplete,
  labelOf,
  saveProfile,
  type FitnessProfile,
  type ProfileInput,
} from './profile';

type Props = {
  session: Session;
  onLogout: () => void;
  /** Il backend ha rifiutato il token (scaduto o non valido). */
  onUnauthorized: () => void;
  /** Cambia quando altrove cambiano i dati (es. nuova misurazione del peso): ricarica il profilo. */
  dataVersion?: number;
  /** Da chiamare dopo un salvataggio, perché il peso può creare una misurazione. */
  onDataChange?: () => void;
};

type State =
  | { status: 'loading' }
  | { status: 'error' }
  | { status: 'ready'; profile: FitnessProfile | null };

export function ProfilePanel({ session, onLogout, onUnauthorized, dataVersion = 0, onDataChange }: Props) {
  const [state, setState] = useState<State>({ status: 'loading' });
  const [editing, setEditing] = useState(false);
  const [saved, setSaved] = useState(false);

  const load = useCallback(async () => {
    // Ricarica silenziosa se il profilo è già visibile: niente "Carico…" a ogni aggiornamento.
    setState(s => (s.status === 'ready' ? s : { status: 'loading' }));
    try {
      setState({ status: 'ready', profile: await fetchProfile(session.token) });
    } catch (err) {
      if (statusOf(err) === 401) onUnauthorized();
      else setState({ status: 'error' });
    }
  }, [session.token, onUnauthorized]);

  useEffect(() => {
    void load();
  }, [load, dataVersion]);

  async function handleSave(input: ProfileInput) {
    try {
      const profile = await saveProfile(session.token, input);
      setState({ status: 'ready', profile });
      setEditing(false);
      setSaved(true);
      onDataChange?.();
    } catch (err) {
      if (statusOf(err) === 401) {
        onUnauthorized();
        return;
      }
      throw err;
    }
  }

  return (
    <section className="form-panel">
      {state.status === 'loading' && (
        <>
          <span className="eyebrow">UN ATTIMO</span>
          <h2>Carico il tuo profilo…</h2>
        </>
      )}

      {state.status === 'error' && (
        <>
          <span className="eyebrow">QUALCOSA NON VA</span>
          <h2>Profilo non disponibile</h2>
          <p>Non riesco a raggiungere il server. Controlla che il backend sia avviato.</p>
          <button type="button" className="primary" onClick={() => void load()}>
            Riprova
          </button>
        </>
      )}

      {state.status === 'ready' && (state.profile === null || editing) && (
        <>
          <span className="eyebrow">{state.profile ? 'MODIFICA PROFILO' : 'PRIMO PASSO'}</span>
          <h2>{state.profile ? 'Aggiorna i tuoi dati' : 'Raccontaci di te'}</h2>
          <p>
            {state.profile
              ? 'Tieni aggiornati peso e obiettivi: il coaching si baserà su questi dati.'
              : 'Bastano pochi dati per impostare il tuo percorso. Potrai modificarli quando vuoi.'}
          </p>
          <ProfileForm
            initial={state.profile}
            onSubmit={handleSave}
            onCancel={state.profile ? () => setEditing(false) : undefined}
          />
        </>
      )}

      {state.status === 'ready' && state.profile && !editing && (
        <ProfileSummary
          profile={state.profile}
          saved={saved}
          onEdit={() => {
            setSaved(false);
            setEditing(true);
          }}
        />
      )}

      <div className="session-bar">
        <span title={session.email}>
          <UserRound size={15} /> {session.email}
        </span>
        <button type="button" className="link-button" onClick={onLogout}>
          <LogOut size={15} /> Esci
        </button>
      </div>
    </section>
  );
}

function ProfileSummary({ profile, saved, onEdit }: { profile: FitnessProfile; saved: boolean; onEdit: () => void }) {
  const weight = profile.weightKg.toLocaleString('it-IT', { maximumFractionDigits: 1 });
  const stats = [
    { icon: <Ruler size={16} />, label: 'Altezza', value: `${profile.heightCm} cm` },
    { icon: <Scale size={16} />, label: 'Peso', value: `${weight} kg` },
    {
      icon: <CalendarDays size={16} />,
      label: 'Età',
      value: `${ageFrom(profile.birthDate)} anni${profile.sex ? ` · ${labelOf(SEXES, profile.sex)}` : ''}`,
    },
    { icon: <Dumbbell size={16} />, label: 'Allenamenti', value: `${profile.trainingDaysPerWeek} / settimana` },
    {
      icon: <Footprints size={16} />,
      label: 'Attività',
      value: profile.activityLevel ? labelOf(ACTIVITY_LEVELS, profile.activityLevel) : 'Da indicare',
    },
    { icon: <Target size={16} />, label: 'Obiettivo', value: labelOf(GOALS, profile.fitnessGoal) },
    { icon: <TrendingUp size={16} />, label: 'Esperienza', value: labelOf(LEVELS, profile.experienceLevel) },
  ];

  return (
    <>
      <span className="eyebrow">IL TUO PROFILO</span>
      <h2>Tutto pronto.</h2>
      <p>Questi sono i dati da cui partirà il tuo coaching.</p>
      {saved && (
        <div role="status" className="status">
          Profilo salvato.
        </div>
      )}
      {isIncomplete(profile) && (
        <div className="status warn">
          Aggiungi <strong>sesso</strong> e <strong>attività quotidiana</strong>: servono per calcolare calorie e
          macronutrienti.{' '}
          <button type="button" className="link-button inline" onClick={onEdit}>
            Completa ora
          </button>
        </div>
      )}
      <dl className="stats">
        {stats.map(s => (
          <div key={s.label}>
            <dt>
              {s.icon} {s.label}
            </dt>
            <dd>{s.value}</dd>
          </div>
        ))}
      </dl>
      <button type="button" className="secondary" onClick={onEdit}>
        <Pencil size={17} /> Modifica profilo
      </button>
    </>
  );
}
