import { useCallback, useEffect, useState } from 'react';
import { Droplets, Dumbbell, Flame, Info, Leaf, TrendingDown, TrendingUp, Minus } from 'lucide-react';
import { statusOf, type Session } from './auth';
import {
  fetchTargets,
  formatKcal,
  formatLiters,
  formatWeeklyChange,
  macroShares,
  type Targets,
  type TargetsResult,
} from './targets';

type Props = {
  session: Session;
  onUnauthorized: () => void;
  /** Cambia quando cambiano profilo o peso: gli obiettivi si ricalcolano. */
  dataVersion?: number;
};

type State = { status: 'loading' } | { status: 'error' } | TargetsResult;

export function TargetsCard({ session, onUnauthorized, dataVersion = 0 }: Props) {
  const [state, setState] = useState<State>({ status: 'loading' });

  const load = useCallback(async () => {
    try {
      setState(await fetchTargets(session.token));
    } catch (err) {
      if (statusOf(err) === 401) onUnauthorized();
      else setState({ status: 'error' });
    }
  }, [session.token, onUnauthorized]);

  useEffect(() => {
    void load();
  }, [load, dataVersion]);

  return (
    <section className="card targets" aria-labelledby="targets-title">
      <div className="card-head">
        <h3 id="targets-title">
          <Flame size={18} aria-hidden="true" /> Obiettivi giornalieri
        </h3>
        <span className="card-sub">stimati dal tuo profilo</span>
      </div>

      {state.status === 'loading' && <p className="muted">Calcolo i tuoi obiettivi…</p>}
      {state.status === 'error' && (
        <div role="alert" className="status error">
          Non riesco a calcolare gli obiettivi.{' '}
          <button type="button" className="link-button inline" onClick={() => void load()}>
            Riprova
          </button>
        </div>
      )}
      {state.status === 'no-profile' && (
        <p className="muted">Compila il tuo profilo (icona in alto a destra): calcoleremo calorie e macronutrienti su misura per te.</p>
      )}
      {state.status === 'incomplete' && (
        <p className="muted">
          Per calcolare calorie e macronutrienti mancano <strong>sesso</strong> e <strong>attività quotidiana</strong>:
          aggiungili dal tuo profilo (icona in alto a destra).
        </p>
      )}
      {state.status === 'ok' && <TargetsView t={state.targets} />}
    </section>
  );
}

function TargetsView({ t }: { t: Targets }) {
  const shares = macroShares(t);
  const macros = [
    { key: 'protein', label: 'Proteine', grams: t.proteinG, share: shares.protein },
    { key: 'carbs', label: 'Carboidrati', grams: t.carbsG, share: shares.carbs },
    { key: 'fat', label: 'Grassi', grams: t.fatG, share: shares.fat },
  ] as const;
  const Trend = t.expectedWeeklyChangeKg < -0.04 ? TrendingDown : t.expectedWeeklyChangeKg > 0.04 ? TrendingUp : Minus;
  const adjustment =
    t.adjustmentKcal < 0
      ? `deficit di ${formatKcal(-t.adjustmentKcal)} kcal`
      : t.adjustmentKcal > 0
        ? `surplus di ${formatKcal(t.adjustmentKcal)} kcal`
        : 'nessun deficit né surplus';

  return (
    <>
      <div className="targets-hero">
        <div>
          <strong className="targets-kcal">{formatKcal(t.calories)}</strong> <span className="unit">kcal al giorno</span>
        </div>
        <span className="tile-sub">
          <Trend size={14} aria-hidden="true" /> {formatWeeklyChange(t.expectedWeeklyChangeKg)} · fabbisogno{' '}
          {formatKcal(t.tdeeKcal)} kcal, {adjustment}
        </span>
        {t.tdeeSource === 'OBSERVED' && (
          <span className="coach-badge observed-badge">Calcolato sui tuoi dati · {t.observedDays} giorni di diario</span>
        )}
      </div>

      <div
        className="macro-bar"
        role="img"
        aria-label={`Ripartizione delle calorie: proteine ${shares.protein}%, carboidrati ${shares.carbs}%, grassi ${shares.fat}%`}
      >
        {macros.map(m => (
          <span key={m.key} className={`macro-seg ${m.key}`} style={{ flexGrow: m.share }} />
        ))}
      </div>
      <ul className="macro-legend">
        {macros.map(m => (
          <li key={m.key}>
            <span className={`swatch ${m.key}`} aria-hidden="true" />
            <span className="macro-name">{m.label}</span>
            <strong>{m.grams} g</strong>
            <span className="macro-share">{m.share}%</span>
          </li>
        ))}
      </ul>

      <dl className="targets-extra">
        <div>
          <dt><Leaf size={14} aria-hidden="true" /> Fibre</dt>
          <dd>{t.fiberG} g</dd>
        </div>
        <div>
          <dt><Droplets size={14} aria-hidden="true" /> Acqua</dt>
          <dd>{formatLiters(t.waterMl)}</dd>
        </div>
        <div>
          <dt><Dumbbell size={14} aria-hidden="true" /> Allenamenti</dt>
          <dd>{t.trainingSessionsPerWeek} / settimana</dd>
        </div>
      </dl>

      {t.notes.length > 0 && (
        <ul className="targets-notes">
          {t.notes.map(n => (
            <li key={n}>
              <Info size={15} aria-hidden="true" /> {n}
            </li>
          ))}
        </ul>
      )}

      <details className="targets-how">
        <summary>Come li calcoliamo</summary>
        <ul>
          <li>
            Metabolismo basale (formula Mifflin-St Jeor): <strong>{formatKcal(t.bmrKcal)} kcal</strong>, da età ({t.age}{' '}
            anni), sesso, altezza e peso.
          </li>
          <li>
            Fattore di attività <strong>{t.activityFactor.toLocaleString('it-IT')}</strong>: attività quotidiana più 0,05
            per ogni allenamento settimanale. Fabbisogno stimato: <strong>{formatKcal(t.formulaTdeeKcal)} kcal</strong>.
          </li>
          {t.tdeeSource === 'OBSERVED' ? (
            <li>
              Dai tuoi dati reali ({t.observedDays} giorni di diario e l'andamento del peso) il fabbisogno risulta di{' '}
              <strong>{formatKcal(t.observedTdeeKcal ?? t.tdeeKcal)} kcal</strong>: usiamo questo
              {t.observedTdeeKcal !== null && t.observedTdeeKcal !== t.tdeeKcal
                ? `, limitato a ${formatKcal(t.tdeeKcal)} kcal (massimo ±20% dalla stima)`
                : ''}
              .
            </li>
          ) : (
            <li>
              Con almeno 10 giorni di diario completi e due pesate a 10 giorni di distanza, il fabbisogno verrà corretto
              sui tuoi dati reali (calorie mangiate e andamento del peso).
            </li>
          )}
          <li>Obiettivo: {adjustment}. Il deficit non supera il 20% (max 750 kcal), il surplus il 10% (max 300 kcal).</li>
          <li>
            Proteine in base al peso e all'obiettivo, grassi circa al 25% delle calorie, carboidrati il resto. BMI attuale:{' '}
            {t.bmi.toLocaleString('it-IT')}.
          </li>
          <li>Gli obiettivi si aggiornano da soli quando registri un nuovo peso.</li>
        </ul>
        <p className="coach-disclaimer">
          Sono stime di partenza per persone adulte in salute, non una prescrizione: in caso di patologie, gravidanza o
          dubbi rivolgiti a un medico o a un nutrizionista.
        </p>
      </details>
    </>
  );
}
