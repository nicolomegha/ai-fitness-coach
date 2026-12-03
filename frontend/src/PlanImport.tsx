import { useId, useMemo, useState, type ChangeEvent } from 'react';
import { Camera, Plus, Save, Sparkles, Trash2, X } from 'lucide-react';
import { AiConsentPrompt } from './AiConsentPrompt';
import { statusOf, type Session } from './auth';
import { photoToJpegBase64 } from './nutrition';
import {
  errorCodeOf,
  readPlanImport,
  saveImportedPlan,
  trainingErrorText,
  type Exercise,
  type PlanContent,
  type PlanState,
} from './training';

type Props = {
  session: Session;
  catalog: Exercise[];
  onSaved: (state: PlanState) => void;
  onCancel: () => void;
  onUnauthorized: () => void;
};

type DraftExercise = { uid: number; name: string; sets: string; reps: string; rest: string; notes: string };
type DraftSession = { uid: number; name: string; focus: string; exercises: DraftExercise[] };
type Draft = { title: string; summary: string; tips: string[]; sessions: DraftSession[] };

let nextUid = 1;
const uid = () => nextUid++;
const blankExercise = (): DraftExercise => ({ uid: uid(), name: '', sets: '3', reps: '10', rest: '90', notes: '' });
const blankSession = (n: number): DraftSession => ({
  uid: uid(),
  name: `Giorno ${String.fromCharCode(64 + n)}`,
  focus: '',
  exercises: [blankExercise()],
});

/** Confronto dei nomi senza maiuscole, accenti e spazi doppi. */
export function normalizeName(name: string) {
  return name.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().replace(/\s+/g, ' ').trim();
}

function toDraft(c: PlanContent): Draft {
  return {
    title: c.title,
    summary: c.summary,
    tips: c.tips,
    sessions: c.sessions.map(s => ({
      uid: uid(),
      name: s.name,
      focus: s.focus,
      exercises: s.exercises.map(e => ({
        uid: uid(),
        name: e.name,
        sets: String(e.sets),
        reps: e.reps === '—' ? '' : e.reps,
        rest: String(e.restSec),
        notes: e.notes ?? '',
      })),
    })),
  };
}

const int = (v: string, fallback: number) => {
  const n = Math.round(Number(v.replace(',', '.')));
  return Number.isFinite(n) && v.trim() !== '' ? n : fallback;
};

/**
 * Carica la scheda che l'utente ha già (es. quella della palestra): foto o testo letti dall'AI, oppure scritta a mano.
 * La bozza si controlla e si corregge prima di salvarla come piano attivo.
 */
export function PlanImport({ session, catalog, onSaved, onCancel, onUnauthorized }: Props) {
  const id = useId();
  const byName = useMemo(() => new Map(catalog.map(e => [normalizeName(e.name), e])), [catalog]);
  const [photo, setPhoto] = useState<{ base64: string; preview: string } | null>(null);
  const [text, setText] = useState('');
  const [draft, setDraft] = useState<Draft | null>(null);
  const [busy, setBusy] = useState(false);
  const [preparing, setPreparing] = useState(false);
  const [error, setError] = useState('');
  const [needsConsent, setNeedsConsent] = useState(false);

  async function pickPhoto(e: ChangeEvent<HTMLInputElement>) {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    setPreparing(true);
    setError('');
    try {
      const base64 = await photoToJpegBase64(file);
      setPhoto({ base64, preview: `data:image/jpeg;base64,${base64}` });
    } catch {
      setError('Non riesco ad aprire questa immagine. Prova con un\'altra foto o con uno screenshot.');
    } finally {
      setPreparing(false);
    }
  }

  function fail(err: unknown, reading: boolean) {
    const { code } = errorCodeOf(err);
    if (statusOf(err) === 401) onUnauthorized();
    else if (code === 'AI_CONSENT_REQUIRED') setNeedsConsent(true);
    else if (reading && code === 'AI_UNAVAILABLE') setError('L\'AI non è riuscita a leggere la scheda. Riprova tra poco, oppure scrivila a mano.');
    else setError(trainingErrorText(err));
  }

  async function read() {
    setBusy(true);
    setError('');
    setNeedsConsent(false);
    try {
      const res = await readPlanImport(session.token, photo ? { image: photo.base64, text: text.trim() || undefined } : { text: text.trim() });
      setDraft(toDraft(res.draft));
    } catch (err) {
      fail(err, true);
    } finally {
      setBusy(false);
    }
  }

  async function save() {
    if (!draft) return;
    setBusy(true);
    setError('');
    try {
      const content: PlanContent = {
        title: draft.title,
        summary: draft.summary,
        tips: draft.tips,
        sessions: draft.sessions.map((s, i) => ({
          day: i + 1,
          name: s.name,
          focus: s.focus,
          type: 'GYM',
          minutes: null,
          exercises: s.exercises
            .filter(e => e.name.trim())
            .map(e => ({
              exerciseKey: byName.get(normalizeName(e.name))?.key ?? null,
              name: e.name.trim(),
              sets: int(e.sets, 3),
              reps: e.reps.trim(),
              restSec: int(e.rest, 0),
              notes: e.notes.trim() || null,
            })),
        })),
      };
      if (!content.sessions.some(s => s.exercises.length > 0)) {
        setError('Aggiungi almeno un esercizio prima di salvare.');
        return;
      }
      onSaved(await saveImportedPlan(session.token, content));
    } catch (err) {
      fail(err, false);
    } finally {
      setBusy(false);
    }
  }

  const updateSession = (sid: number, patch: Partial<DraftSession>) =>
    setDraft(d => d && { ...d, sessions: d.sessions.map(s => (s.uid === sid ? { ...s, ...patch } : s)) });
  const updateExercise = (sid: number, eid: number, patch: Partial<DraftExercise>) =>
    setDraft(d => d && {
      ...d,
      sessions: d.sessions.map(s => (s.uid === sid ? { ...s, exercises: s.exercises.map(e => (e.uid === eid ? { ...e, ...patch } : e)) } : s)),
    });

  const errorBox = error && (
    <div role="alert" className="status error">
      {error}
    </div>
  );

  if (!draft) {
    const canRead = !!photo || text.trim().length >= 10;
    return (
      <div className="plan-import" aria-labelledby={`${id}-title`}>
        <div className="plan-import-head">
          <h4 id={`${id}-title`}>Carica la tua scheda</h4>
          <button type="button" className="icon-close" onClick={onCancel} aria-label="Chiudi">
            <X size={18} />
          </button>
        </div>
        <p className="muted">
          Hai già una scheda della palestra? Fotografala o incolla il testo: l'AI la trascrive e tu la controlli prima di salvarla.
          Poi la segui con il timer, i carichi della volta scorsa e i progressi.
        </p>

        <div className="photo-pick">
          {photo ? (
            <div className="photo-preview">
              <img src={photo.preview} alt="Foto della scheda da leggere" />
              <button type="button" className="icon-close" onClick={() => setPhoto(null)} aria-label="Togli la foto">
                <X size={16} />
              </button>
            </div>
          ) : (
            <label htmlFor={`${id}-photo`} className="secondary compact file-button">
              <Camera size={15} aria-hidden="true" /> {preparing ? 'Preparo la foto…' : 'Fotografa la scheda'}
            </label>
          )}
          <input id={`${id}-photo`} type="file" accept="image/*" className="sr-only" onChange={e => void pickPhoto(e)} />
        </div>

        <label htmlFor={`${id}-text`}>{photo ? 'Note (facoltative)' : 'Oppure incolla il testo della scheda'}</label>
        <textarea
          id={`${id}-text`}
          value={text}
          onChange={e => setText(e.target.value)}
          rows={photo ? 2 : 5}
          maxLength={photo ? 300 : 6000}
          placeholder={photo ? 'Es. il giorno C è sul retro, i recuperi sono in secondi'
            : 'Es.\nGiorno A – Petto\nPanca piana 4x8 rec 90"\nCroci manubri 3x12\n\nGiorno B – Gambe\nSquat 5x5 rec 2\''}
        />

        <div className="coach-actions">
          <button type="button" className="primary compact" onClick={() => void read()} disabled={busy || preparing || !canRead}>
            <Sparkles size={15} aria-hidden="true" /> {busy ? 'Leggo la scheda…' : 'Leggi la scheda'}
          </button>
          <button type="button" className="link-button" onClick={() => setDraft({ title: 'La mia scheda', summary: '', tips: [], sessions: [blankSession(1)] })}>
            Scrivila a mano
          </button>
        </div>
        {busy && (
          <div className="coach-thinking" role="status">
            <span className="dot-pulse" aria-hidden="true" /> Leggo la scheda: può volerci qualche secondo…
          </div>
        )}
        {needsConsent && (
          <AiConsentPrompt
            session={session}
            feature="leggere la scheda con l'AI"
            onGranted={() => {
              setNeedsConsent(false);
              void read();
            }}
            onUnauthorized={onUnauthorized}
          />
        )}
        {errorBox}
        {photo && <p className="coach-disclaimer">La foto viene inviata a Groq per la lettura e non viene salvata.</p>}
      </div>
    );
  }

  return (
    <div className="plan-import" aria-labelledby={`${id}-title`}>
      <div className="plan-import-head">
        <h4 id={`${id}-title`}>Controlla la scheda</h4>
        <button type="button" className="icon-close" onClick={onCancel} aria-label="Chiudi">
          <X size={18} />
        </button>
      </div>
      <p className="muted">
        Correggi quello che serve. Gli esercizi che riconosco hanno i suggerimenti di carico; gli altri li registri comunque.
      </p>

      <label htmlFor={`${id}-name`}>Nome della scheda</label>
      <input id={`${id}-name`} value={draft.title} maxLength={80} onChange={e => setDraft({ ...draft, title: e.target.value })} />

      <datalist id={`${id}-catalog`}>
        {catalog.map(e => (
          <option key={e.key} value={e.name} />
        ))}
      </datalist>

      {draft.sessions.map((s, si) => (
        <fieldset key={s.uid} className="import-session">
          <legend>Seduta {si + 1}</legend>
          <div className="field-row">
            <div>
              <label htmlFor={`${id}-s${s.uid}-name`}>Nome</label>
              <input id={`${id}-s${s.uid}-name`} value={s.name} maxLength={60} onChange={e => updateSession(s.uid, { name: e.target.value })} />
            </div>
            <div>
              <label htmlFor={`${id}-s${s.uid}-focus`}>Muscoli o obiettivo</label>
              <input id={`${id}-s${s.uid}-focus`} value={s.focus} maxLength={80} placeholder="Es. petto e tricipiti"
                onChange={e => updateSession(s.uid, { focus: e.target.value })} />
            </div>
          </div>

          <ol className="import-exercises">
            {s.exercises.map((e, ei) => {
              const known = byName.has(normalizeName(e.name));
              const label = e.name.trim() || `esercizio ${ei + 1}`;
              return (
                <li key={e.uid} className="import-exercise">
                  <div className="import-exercise-name">
                    <input
                      aria-label={`Esercizio ${ei + 1} della seduta ${si + 1}`}
                      list={`${id}-catalog`}
                      value={e.name}
                      maxLength={60}
                      placeholder="Nome dell'esercizio"
                      onChange={ev => updateExercise(s.uid, e.uid, { name: ev.target.value })}
                    />
                    <button type="button" className="delete-button" aria-label={`Togli ${label}`}
                      onClick={() => updateSession(s.uid, { exercises: s.exercises.filter(x => x.uid !== e.uid) })}>
                      <Trash2 size={15} />
                    </button>
                  </div>
                  {e.name.trim() && !known && <small className="muted-note">Non è nel catalogo: niente suggerimenti di carico.</small>}
                  <div className="import-exercise-values">
                    <label>
                      Serie
                      <input inputMode="numeric" value={e.sets} maxLength={2} onChange={ev => updateExercise(s.uid, e.uid, { sets: ev.target.value })} />
                    </label>
                    <label>
                      Rip./durata
                      <input value={e.reps} maxLength={24} placeholder="8-10" onChange={ev => updateExercise(s.uid, e.uid, { reps: ev.target.value })} />
                    </label>
                    <label>
                      Recupero (s)
                      <input inputMode="numeric" value={e.rest} maxLength={3} onChange={ev => updateExercise(s.uid, e.uid, { rest: ev.target.value })} />
                    </label>
                  </div>
                  <input
                    aria-label={`Note per ${label}`}
                    className="import-exercise-notes"
                    value={e.notes}
                    maxLength={200}
                    placeholder="Note (facoltative): superserie, carico, tempo…"
                    onChange={ev => updateExercise(s.uid, e.uid, { notes: ev.target.value })}
                  />
                </li>
              );
            })}
          </ol>
          <div className="import-session-actions">
            <button type="button" className="link-button" onClick={() => updateSession(s.uid, { exercises: [...s.exercises, blankExercise()] })}>
              <Plus size={14} aria-hidden="true" /> Aggiungi esercizio
            </button>
            {draft.sessions.length > 1 && (
              <button type="button" className="link-button danger"
                onClick={() => setDraft({ ...draft, sessions: draft.sessions.filter(x => x.uid !== s.uid) })}>
                Togli la seduta
              </button>
            )}
          </div>
        </fieldset>
      ))}

      {draft.sessions.length < 7 && (
        <button type="button" className="secondary compact"
          onClick={() => setDraft({ ...draft, sessions: [...draft.sessions, blankSession(draft.sessions.length + 1)] })}>
          <Plus size={15} aria-hidden="true" /> Aggiungi seduta
        </button>
      )}

      {errorBox}
      <div className="coach-actions">
        <button type="button" className="primary compact" onClick={() => void save()} disabled={busy}>
          <Save size={15} aria-hidden="true" /> {busy ? 'Salvo…' : 'Salva come mio piano'}
        </button>
        <button type="button" className="link-button" onClick={() => setDraft(null)} disabled={busy}>
          Ricomincia
        </button>
      </div>
      <p className="coach-disclaimer">La scheda sostituisce il piano attuale. Puoi crearne uno nuovo quando vuoi.</p>
    </div>
  );
}
