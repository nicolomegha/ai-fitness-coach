import React, { useEffect, useId, useRef, useState } from 'react';
import { AiConsentPrompt } from './AiConsentPrompt';
import { BarcodeScanner } from './BarcodeScanner';
import { Camera, ChevronLeft, Loader2, PenLine, Plus, ScanBarcode, Search, Sparkles, Trash2, X } from 'lucide-react';
import { statusOf, type Session } from './auth';
import {
  MEALS,
  addEntry,
  apiErrorOf,
  estimateMeal,
  estimateMealPhoto,
  photoToJpegBase64,
  fetchProduct,
  fetchRecentFoods,
  fmt,
  fmt1,
  forPortion,
  nutritionErrorText,
  round1,
  searchFoods,
  sumNutrients,
  type EntryInput,
  type EstimatedItem,
  type FoodItem,
  type Meal,
  type SearchResult,
} from './nutrition';

type Props = {
  session: Session;
  meal: Meal;
  date: string;
  onAdded: () => void;
  onClose: () => void;
  onUnauthorized: () => void;
};

type Mode = 'search' | 'ai' | 'manual';

const MODES: { value: Mode; label: string; icon: React.ReactNode }[] = [
  { value: 'search', label: 'Cerca', icon: <Search size={15} aria-hidden="true" /> },
  { value: 'ai', label: 'Foto o testo', icon: <Camera size={15} aria-hidden="true" /> },
  { value: 'manual', label: 'Manuale', icon: <PenLine size={15} aria-hidden="true" /> },
];

export function AddFoodPanel({ session, meal, date, onAdded, onClose, onUnauthorized }: Props) {
  const [mode, setMode] = useState<Mode>('search');
  const mealLabel = MEALS.find(m => m.value === meal)!.label;

  /** Salva uno o più alimenti; un 401 chiude la sessione, gli altri errori tornano al chiamante. */
  async function save(entries: Omit<EntryInput, 'eatenOn' | 'meal'>[]) {
    try {
      for (const e of entries) {
        await addEntry(session.token, { ...e, eatenOn: date, meal });
      }
      onAdded();
    } catch (err) {
      if (statusOf(err) === 401) onUnauthorized();
      throw err;
    }
  }

  return (
    <div className="add-food" role="group" aria-label={`Aggiungi a ${mealLabel}`}>
      <div className="add-food-head">
        <div className="segmented" role="tablist" aria-label="Come vuoi aggiungere">
          {MODES.map(m => (
            <button
              key={m.value}
              type="button"
              role="tab"
              aria-selected={mode === m.value}
              onClick={() => setMode(m.value)}
            >
              {m.icon} {m.label}
            </button>
          ))}
        </div>
        <button type="button" className="icon-close" onClick={onClose} aria-label="Chiudi">
          <X size={18} />
        </button>
      </div>

      {mode === 'search' && <SearchMode session={session} mealLabel={mealLabel} onSave={save} onUnauthorized={onUnauthorized} />}
      {mode === 'ai' && <AiMode session={session} mealLabel={mealLabel} onSave={save} onUnauthorized={onUnauthorized} />}
      {mode === 'manual' && <ManualMode mealLabel={mealLabel} onSave={save} />}
    </div>
  );
}

type ModeProps = {
  session: Session;
  mealLabel: string;
  onSave: (entries: Omit<EntryInput, 'eatenOn' | 'meal'>[]) => Promise<void>;
  onUnauthorized: () => void;
};

// ------------------------------------------------------------------------------------------ Cerca

function SearchMode({ session, mealLabel, onSave, onUnauthorized }: ModeProps) {
  const [query, setQuery] = useState('');
  const [result, setResult] = useState<SearchResult | null>(null);
  const [recent, setRecent] = useState<FoodItem[]>([]);
  const [searching, setSearching] = useState(false);
  const [error, setError] = useState('');
  const [selected, setSelected] = useState<FoodItem | null>(null);
  const [loadingCode, setLoadingCode] = useState<string | null>(null);
  const [scanning, setScanning] = useState(false);
  const inputId = useId();

  /** Codice letto dallo scanner: si cercano i valori del prodotto su Open Food Facts. */
  async function scanned(code: string) {
    setScanning(false);
    setError('');
    setLoadingCode(code);
    try {
      const product = await fetchProduct(session.token, code);
      if (product) setSelected(product);
      else setError(`Prodotto ${code} non trovato su Open Food Facts (o senza valori nutrizionali). Cercalo per nome o usa Manuale.`);
    } catch (err) {
      if (statusOf(err) === 401) onUnauthorized();
      else setError(nutritionErrorText(apiErrorOf(err)));
    } finally {
      setLoadingCode(null);
    }
  }

  useEffect(() => {
    fetchRecentFoods(session.token).then(setRecent).catch(err => {
      if (statusOf(err) === 401) onUnauthorized();
    });
  }, [session.token, onUnauthorized]);

  // Ricerca mentre si scrive, con una breve attesa per non chiamare il server a ogni tasto.
  useEffect(() => {
    const q = query.trim();
    if (q.length < 2) {
      setResult(null);
      setSearching(false);
      return;
    }
    const controller = new AbortController();
    setSearching(true);
    const timer = setTimeout(() => {
      searchFoods(session.token, q, controller.signal)
        .then(r => {
          setResult(r);
          setError('');
        })
        .catch(err => {
          if (controller.signal.aborted) return;
          if (statusOf(err) === 401) onUnauthorized();
          else setError(nutritionErrorText(apiErrorOf(err)));
        })
        .finally(() => {
          if (!controller.signal.aborted) setSearching(false);
        });
    }, 350);
    return () => {
      clearTimeout(timer);
      controller.abort();
    };
  }, [query, session.token, onUnauthorized]);

  async function choose(item: FoodItem) {
    setError('');
    if (!item.needsDetails) {
      setSelected(item);
      return;
    }
    setLoadingCode(item.ref);
    try {
      const detailed = await fetchProduct(session.token, item.ref!);
      if (detailed) setSelected(detailed);
      else setError('Questo prodotto non ha i valori nutrizionali su Open Food Facts. Scegline un altro.');
    } catch (err) {
      if (statusOf(err) === 401) onUnauthorized();
      else setError(nutritionErrorText(apiErrorOf(err)));
    } finally {
      setLoadingCode(null);
    }
  }

  if (selected) {
    return <PortionEditor item={selected} mealLabel={mealLabel} onBack={() => setSelected(null)} onSave={onSave} />;
  }
  if (scanning) {
    return <BarcodeScanner onDetected={code => void scanned(code)} onClose={() => setScanning(false)} />;
  }

  const showingRecent = query.trim().length < 2;
  const groups: { title: string; items: FoodItem[]; note?: string }[] = showingRecent
    ? [{ title: 'Usati di recente', items: recent }]
    : [
        { title: 'Usati di recente', items: result?.recent ?? [] },
        { title: 'Alimenti di base', items: result?.base ?? [], note: 'valori medi' },
        { title: 'Prodotti confezionati', items: result?.products ?? [], note: 'Open Food Facts' },
      ];

  return (
    <div className="search-mode">
      <label htmlFor={inputId} className="sr-only">
        Cerca un alimento
      </label>
      <div className="search-field">
        <Search size={17} aria-hidden="true" />
        <input
          id={inputId}
          type="search"
          value={query}
          onChange={e => setQuery(e.target.value)}
          placeholder="Cerca: pasta, yogurt greco, Barilla…"
          autoComplete="off"
          autoFocus
        />
        {searching && <Loader2 size={17} className="spin" aria-label="Ricerca in corso" />}
      </div>
      <button type="button" className="link-button scan-button" onClick={() => setScanning(true)} disabled={loadingCode !== null}>
        {loadingCode !== null && !query ? <Loader2 size={15} className="spin" /> : <ScanBarcode size={15} />} Scansiona codice a barre
      </button>

      {error && (
        <div role="alert" className="status error">
          {error}
        </div>
      )}

      <div className="food-results" aria-live="polite">
        {groups
          .filter(g => g.items.length > 0)
          .map(g => (
            <section key={g.title}>
              <h4>
                {g.title} {g.note && <span className="muted-note">· {g.note}</span>}
              </h4>
              <ul>
                {g.items.map(item => (
                  <li key={`${item.source}-${item.ref ?? item.name}-${item.brand ?? ''}`}>
                    <button type="button" className="food-option" onClick={() => void choose(item)} disabled={loadingCode !== null}>
                      <span className="food-option-name">
                        {item.name}
                        {item.brand && <small> · {item.brand}</small>}
                      </span>
                      <span className="food-option-meta">
                        {loadingCode === item.ref && item.needsDetails ? (
                          <Loader2 size={15} className="spin" aria-label="Carico i valori" />
                        ) : item.per100g ? (
                          `${fmt(item.per100g.kcal)} kcal / 100 g`
                        ) : (
                          'vedi valori'
                        )}
                      </span>
                    </button>
                  </li>
                ))}
              </ul>
            </section>
          ))}

        {!showingRecent && result && !searching && result.base.length + result.recent.length + result.products.length === 0 && (
          <p className="muted">
            Nessun risultato. Prova con un nome più generico, oppure usa <strong>Descrivi con AI</strong> o{' '}
            <strong>Manuale</strong>.
          </p>
        )}
        {!showingRecent && result?.productsUnavailable && (
          <p className="muted-note">Open Food Facts non risponde: per ora vedi solo gli alimenti di base.</p>
        )}
        {showingRecent && recent.length === 0 && (
          <p className="muted">Scrivi il nome di un alimento. Quelli che aggiungi compariranno qui per la prossima volta.</p>
        )}
      </div>
      <p className="coach-disclaimer">
        Prodotti confezionati da Open Food Facts (dati aperti, licenza ODbL): controlla i valori sull'etichetta.
      </p>
    </div>
  );
}

function PortionEditor({
  item,
  mealLabel,
  onBack,
  onSave,
}: {
  item: FoodItem;
  mealLabel: string;
  onBack: () => void;
  onSave: ModeProps['onSave'];
}) {
  const [grams, setGrams] = useState(String(item.servingGrams ?? 100));
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const gramsId = useId();
  const value = Number(grams.replace(',', '.'));
  const valid = Number.isFinite(value) && value >= 1 && value <= 5000;
  const n = valid && item.per100g ? forPortion(item.per100g, value) : null;

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    if (!n) return;
    setBusy(true);
    setError('');
    try {
      await onSave([{ ...n, name: item.name, brand: item.brand, grams: round1(value), source: item.source, sourceRef: item.ref }]);
    } catch (err) {
      setError(nutritionErrorText(apiErrorOf(err)));
      setBusy(false);
    }
  }

  return (
    <form className="portion" onSubmit={handleSubmit}>
      <button type="button" className="link-button" onClick={onBack}>
        <ChevronLeft size={15} /> Torna ai risultati
      </button>
      <h4 className="portion-name">
        {item.name}
        {item.brand && <small> · {item.brand}</small>}
      </h4>
      <label htmlFor={gramsId}>Quantità (g)</label>
      <input
        id={gramsId}
        type="number"
        inputMode="decimal"
        min={1}
        max={5000}
        step="any"
        value={grams}
        onChange={e => setGrams(e.target.value)}
        required
        autoFocus
      />
      {n && <NutrientLine n={n} />}
      {error && (
        <div role="alert" className="status error">
          {error}
        </div>
      )}
      <button type="submit" className="primary compact" disabled={!n || busy}>
        <Plus size={17} /> {busy ? 'Aggiungo…' : `Aggiungi a ${mealLabel}`}
      </button>
    </form>
  );
}

// ------------------------------------------------------------------------------- Descrivi con AI

type EditableItem = { key: number; name: string; grams: string; kcal: string; proteinG: string; carbsG: string; fatG: string; fiberG: number | null };

function toEditable(items: EstimatedItem[]): EditableItem[] {
  return items.map((i, key) => ({
    key,
    name: i.name,
    grams: i.grams === null ? '' : String(i.grams),
    kcal: String(i.kcal),
    proteinG: String(i.proteinG),
    carbsG: String(i.carbsG),
    fatG: String(i.fatG),
    fiberG: i.fiberG,
  }));
}

function num(text: string) {
  const v = Number(text.replace(',', '.'));
  return Number.isFinite(v) && v >= 0 ? round1(v) : NaN;
}

function AiMode({ session, mealLabel, onSave, onUnauthorized }: ModeProps) {
  const [description, setDescription] = useState('');
  const [items, setItems] = useState<EditableItem[] | null>(null);
  const [remaining, setRemaining] = useState<number | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [needsAiConsent, setNeedsAiConsent] = useState(false);
  const [photo, setPhoto] = useState<{ base64: string; preview: string } | null>(null);
  const [preparing, setPreparing] = useState(false);
  const descId = useId();
  const photoId = useId();

  async function pickPhoto(e: React.ChangeEvent<HTMLInputElement>) {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    setError('');
    setPreparing(true);
    try {
      const base64 = await photoToJpegBase64(file);
      setPhoto({ base64, preview: `data:image/jpeg;base64,${base64}` });
      setItems(null);
    } catch {
      setError('Non riesco ad aprire questa foto. Prova con un\'altra o scatta di nuovo.');
    } finally {
      setPreparing(false);
    }
  }

  async function estimate(e?: React.FormEvent) {
    e?.preventDefault();
    if (!photo && description.trim().length < 3) return;
    setBusy(true);
    setError('');
    setNeedsAiConsent(false);
    try {
      const res = photo
        ? await estimateMealPhoto(session.token, photo.base64, description)
        : await estimateMeal(session.token, description.trim());
      setItems(toEditable(res.items));
      setRemaining(res.remainingToday);
      if (res.items.length === 0) {
        setError(photo ? 'Non riconosco cibo nella foto. Prova con una foto più vicina e luminosa, o descrivi il pasto.'
          : 'Non ho riconosciuto alimenti nella descrizione. Prova a riscriverla.');
      }
    } catch (err) {
      const apiError = apiErrorOf(err);
      if (statusOf(err) === 401) onUnauthorized();
      else if (apiError.code === 'AI_CONSENT_REQUIRED') setNeedsAiConsent(true);
      else setError(nutritionErrorText(apiError));
    } finally {
      setBusy(false);
    }
  }

  function update(key: number, field: keyof EditableItem, value: string) {
    setItems(list => list!.map(i => (i.key === key ? { ...i, [field]: value } : i)));
  }

  const parsed = (items ?? []).map(i => ({
    name: i.name.trim(),
    grams: i.grams.trim() === '' ? null : num(i.grams),
    kcal: num(i.kcal),
    proteinG: num(i.proteinG),
    carbsG: num(i.carbsG),
    fatG: num(i.fatG),
    fiberG: i.fiberG,
  }));
  const allValid =
    parsed.length > 0 &&
    parsed.every(
      p => p.name && [p.kcal, p.proteinG, p.carbsG, p.fatG].every(Number.isFinite) && (p.grams === null || (Number.isFinite(p.grams) && p.grams >= 0.1)),
    );

  async function saveAll() {
    if (!allValid) return;
    setBusy(true);
    setError('');
    try {
      await onSave(parsed.map(p => ({ ...p, source: 'AI' as const, sourceRef: null, brand: null })));
    } catch (err) {
      setError(nutritionErrorText(apiErrorOf(err)));
      setBusy(false);
    }
  }

  return (
    <div className="ai-mode">
      <form onSubmit={estimate}>
        <div className="photo-pick">
          {photo ? (
            <div className="photo-preview">
              <img src={photo.preview} alt="Foto del pasto da stimare" />
              <button type="button" className="icon-close" onClick={() => setPhoto(null)} aria-label="Togli la foto">
                <X size={16} />
              </button>
            </div>
          ) : (
            <label htmlFor={photoId} className="secondary compact file-button">
              {preparing ? <Loader2 size={16} className="spin" /> : <Camera size={16} />} Scatta o scegli una foto del piatto
            </label>
          )}
          <input id={photoId} type="file" accept="image/*" className="sr-only" onChange={e => void pickPhoto(e)} />
        </div>
        <label htmlFor={descId}>{photo ? 'Note (facoltative)' : 'Oppure descrivi cosa hai mangiato'}</label>
        <textarea
          id={descId}
          rows={photo ? 2 : 3}
          maxLength={photo ? 300 : 500}
          value={description}
          onChange={e => setDescription(e.target.value)}
          placeholder={photo ? "Es. porzione grande, con 2 cucchiai d'olio, ne ho lasciato metà"
            : "Es. 80 g di pasta al pomodoro con parmigiano, insalata con un cucchiaio d'olio e una mela"}
        />
        <button type="submit" className="secondary compact" disabled={busy || preparing || (!photo && description.trim().length < 3)}>
          {busy && !items ? <Loader2 size={16} className="spin" /> : <Sparkles size={16} />}{' '}
          {busy && !items ? 'Stimo…' : items ? 'Stima di nuovo' : photo ? 'Stima dalla foto' : 'Stima con AI'}
        </button>
        {photo && <p className="coach-disclaimer">La foto viene inviata a Groq per la stima e non viene salvata.</p>}
      </form>

      {needsAiConsent && (
        <AiConsentPrompt
          session={session}
          feature="la stima dei pasti"
          onUnauthorized={onUnauthorized}
          onGranted={() => void estimate()}
        />
      )}

      {error && (
        <div role="alert" className="status error">
          {error}
        </div>
      )}

      {items && items.length > 0 && (
        <div className="estimate">
          <p className="muted">Controlla e correggi i valori stimati prima di aggiungerli.</p>
          <div className="table-wrap">
            <table className="estimate-table">
              <thead>
                <tr>
                  <th scope="col">Alimento</th>
                  <th scope="col" className="num">g</th>
                  <th scope="col" className="num">kcal</th>
                  <th scope="col" className="num">Prot.</th>
                  <th scope="col" className="num">Carb.</th>
                  <th scope="col" className="num">Grassi</th>
                  <th scope="col"><span className="sr-only">Azioni</span></th>
                </tr>
              </thead>
              <tbody>
                {items.map(i => (
                  <tr key={i.key}>
                    <td>
                      <input aria-label="Alimento" value={i.name} maxLength={200} onChange={e => update(i.key, 'name', e.target.value)} />
                    </td>
                    {(['grams', 'kcal', 'proteinG', 'carbsG', 'fatG'] as const).map(f => (
                      <td key={f} className="num">
                        <input
                          aria-label={{ grams: 'Grammi', kcal: 'Calorie', proteinG: 'Proteine', carbsG: 'Carboidrati', fatG: 'Grassi' }[f] + ` di ${i.name}`}
                          inputMode="decimal"
                          value={i[f]}
                          onChange={e => update(i.key, f, e.target.value)}
                        />
                      </td>
                    ))}
                    <td className="actions">
                      <button
                        type="button"
                        className="delete-button"
                        aria-label={`Togli ${i.name}`}
                        onClick={() => setItems(list => list!.filter(x => x.key !== i.key))}
                      >
                        <Trash2 size={14} />
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {allValid && <NutrientLine n={sumNutrients(parsed)} label="Totale" />}
          <button type="button" className="primary compact" onClick={() => void saveAll()} disabled={!allValid || busy}>
            <Plus size={17} /> {busy ? 'Aggiungo…' : `Aggiungi a ${mealLabel}`}
          </button>
        </div>
      )}
      <p className="coach-disclaimer">
        Stima generata dall'AI (Groq) dalla sola descrizione del pasto: è indicativa.
        {remaining !== null && ` Stime rimaste oggi: ${remaining}.`}
      </p>
    </div>
  );
}

// ---------------------------------------------------------------------------------------- Manuale

function ManualMode({ mealLabel, onSave }: { mealLabel: string; onSave: ModeProps['onSave'] }) {
  const [fields, setFields] = useState({ name: '', grams: '', kcal: '', proteinG: '', carbsG: '', fatG: '', fiberG: '' });
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const firstRef = useRef<HTMLInputElement>(null);
  const id = useId();

  useEffect(() => firstRef.current?.focus(), []);

  function set(field: keyof typeof fields, value: string) {
    setFields(f => ({ ...f, [field]: value }));
  }

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    const kcal = num(fields.kcal);
    const values = { proteinG: num(fields.proteinG || '0'), carbsG: num(fields.carbsG || '0'), fatG: num(fields.fatG || '0') };
    const grams = fields.grams.trim() ? num(fields.grams) : null;
    const fiber = fields.fiberG.trim() ? num(fields.fiberG) : null;
    if (!fields.name.trim() || !Number.isFinite(kcal) || Object.values(values).some(v => !Number.isFinite(v))
        || (grams !== null && !(grams >= 0.1)) || (fiber !== null && !Number.isFinite(fiber))) {
      setError('Indica almeno nome e calorie; i valori devono essere numeri positivi.');
      return;
    }
    setBusy(true);
    setError('');
    try {
      await onSave([{ name: fields.name.trim(), grams, kcal, ...values, fiberG: fiber, source: 'MANUAL', brand: null, sourceRef: null }]);
    } catch (err) {
      setError(nutritionErrorText(apiErrorOf(err)));
      setBusy(false);
    }
  }

  const numberField = (field: keyof typeof fields, label: string, required = false) => (
    <div>
      <label htmlFor={`${id}-${field}`}>{label}</label>
      <input
        id={`${id}-${field}`}
        type="number"
        inputMode="decimal"
        min={0}
        step="any"
        value={fields[field]}
        onChange={e => set(field, e.target.value)}
        required={required}
      />
    </div>
  );

  return (
    <form className="manual-mode" onSubmit={handleSubmit}>
      <label htmlFor={`${id}-name`}>Nome</label>
      <input
        id={`${id}-name`}
        ref={firstRef}
        maxLength={200}
        value={fields.name}
        onChange={e => set('name', e.target.value)}
        placeholder="Es. Lasagna della nonna"
        required
      />
      <div className="field-row">
        {numberField('grams', 'Quantità (g, facoltativa)')}
        {numberField('kcal', 'Calorie (kcal)', true)}
      </div>
      <div className="field-row three">
        {numberField('proteinG', 'Proteine (g)')}
        {numberField('carbsG', 'Carboidrati (g)')}
        {numberField('fatG', 'Grassi (g)')}
      </div>
      {error && (
        <div role="alert" className="status error">
          {error}
        </div>
      )}
      <button type="submit" className="primary compact" disabled={busy}>
        <Plus size={17} /> {busy ? 'Aggiungo…' : `Aggiungi a ${mealLabel}`}
      </button>
    </form>
  );
}

export function NutrientLine({ n, label }: { n: { kcal: number; proteinG: number; carbsG: number; fatG: number }; label?: string }) {
  return (
    <p className="nutrient-line">
      {label && <span>{label}: </span>}
      <strong>{fmt(n.kcal)} kcal</strong> · proteine {fmt1(n.proteinG)} g · carboidrati {fmt1(n.carbsG)} g · grassi{' '}
      {fmt1(n.fatG)} g
    </p>
  );
}
