import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react';
import { Activity, CalendarCheck, Minus, Ruler, Scale, TrendingDown, TrendingUp } from 'lucide-react';
import { statusOf, type Session } from './auth';
import { CoachCard } from './CoachCard';
import { CoachChat } from './CoachChat';
import { MeasurementForm } from './MeasurementForm';
import { MeasurementHistory } from './MeasurementHistory';
import { TargetsCard } from './TargetsCard';
import { WeightChart, type Point } from './WeightChart';
import {
  PERIODS,
  createMeasurement,
  deleteMeasurement,
  fetchMeasurements,
  fetchTrend,
  formatChange,
  formatDay,
  formatValue,
  type Measurement,
  type MeasurementInput,
  type MetricTrend,
  type Trend,
} from './measurements';

type Props = {
  session: Session;
  onUnauthorized: () => void;
  /** Colonna laterale sotto il modulo misurazioni (pannello profilo). */
  children?: ReactNode;
  /** Cambia quando cambiano i dati (anche dal profilo): ricarica misurazioni e andamento. */
  dataVersion?: number;
  /** Da chiamare dopo ogni modifica, perché il peso del profilo segue le misurazioni. */
  onDataChange?: () => void;
};

const DAY_MS = 24 * 60 * 60 * 1000;

export function Dashboard({ session, onUnauthorized, children, dataVersion = 0, onDataChange }: Props) {
  const [days, setDays] = useState<number>(30);
  const [measurements, setMeasurements] = useState<Measurement[] | null>(null);
  const [trend, setTrend] = useState<Trend | null>(null);
  const [loadError, setLoadError] = useState(false);

  /** Chiude la sessione se il backend rifiuta il token, poi rilancia l'errore. */
  const guard = useCallback(
    async <T,>(request: Promise<T>): Promise<T> => {
      try {
        return await request;
      } catch (err) {
        if (statusOf(err) === 401) onUnauthorized();
        throw err;
      }
    },
    [onUnauthorized],
  );

  const loadMeasurements = useCallback(async () => {
    try {
      setMeasurements(await guard(fetchMeasurements(session.token)));
      setLoadError(false);
    } catch (err) {
      if (statusOf(err) !== 401) setLoadError(true);
    }
  }, [guard, session.token]);

  const loadTrend = useCallback(async () => {
    try {
      setTrend(await guard(fetchTrend(session.token, days)));
    } catch (err) {
      if (statusOf(err) !== 401) setLoadError(true);
    }
  }, [guard, session.token, days]);

  useEffect(() => {
    void loadMeasurements();
  }, [loadMeasurements, dataVersion]);

  useEffect(() => {
    void loadTrend();
  }, [loadTrend, dataVersion]);

  async function afterChange() {
    if (onDataChange) onDataChange(); // ricarica qui e nel profilo
    else await Promise.all([loadMeasurements(), loadTrend()]);
  }

  async function handleAdd(input: MeasurementInput) {
    await guard(createMeasurement(session.token, input));
    await afterChange();
  }

  async function handleDelete(id: string) {
    await guard(deleteMeasurement(session.token, id));
    await afterChange();
  }

  // Finestra del grafico: ricalcolata quando cambiano periodo o dati.
  const { from, to, points, inPeriod } = useMemo(() => {
    const now = Date.now();
    const start = now - days * DAY_MS;
    const list = measurements ?? [];
    const recent = list.filter(m => new Date(m.measuredAt).getTime() >= start);
    const pts: Point[] = recent
      .filter(m => m.weightKg !== null)
      .map(m => ({ at: new Date(m.measuredAt).getTime(), value: m.weightKg! }))
      .sort((a, b) => a.at - b.at);
    return { from: start, to: now, points: pts, inPeriod: recent.length };
  }, [measurements, days]);

  const latestWeight = measurements?.find(m => m.weightKg !== null);
  const latestWaist = measurements?.find(m => m.waistCm !== null);
  const latest = measurements?.[0];
  const periodLabel = PERIODS.find(p => p.days === days)?.label ?? `${days} giorni`;

  return (
    <main className="app">
      <div className="dash">
        <div className="dash-head">
          <div>
            <span className="eyebrow">LA TUA DASHBOARD</span>
            <h2>I tuoi progressi</h2>
          </div>
          <div className="segmented" role="group" aria-label="Periodo">
            {PERIODS.map(p => (
              <button key={p.days} type="button" aria-pressed={days === p.days} onClick={() => setDays(p.days)}>
                {p.label}
              </button>
            ))}
          </div>
        </div>

        {loadError && (
          <div role="alert" className="status error">
            Non riesco a caricare le misurazioni. Controlla che il backend sia avviato.{' '}
            <button type="button" className="link-button inline" onClick={() => { void loadMeasurements(); void loadTrend(); }}>
              Riprova
            </button>
          </div>
        )}

        <div className="tiles">
          <StatTile
            icon={<Scale size={16} />}
            label="Peso attuale"
            value={latestWeight ? formatValue(latestWeight.weightKg!) : null}
            unit="kg"
            trend={trend?.weightKg ?? null}
            periodLabel={periodLabel}
          />
          <StatTile
            icon={<Ruler size={16} />}
            label="Vita"
            value={latestWaist ? formatValue(latestWaist.waistCm!) : null}
            unit="cm"
            trend={trend?.waistCm ?? null}
            periodLabel={periodLabel}
          />
          <div className="tile">
            <span className="tile-label"><CalendarCheck size={16} /> Misurazioni</span>
            <strong className="tile-value">{measurements ? inPeriod : '—'}</strong>
            <span className="tile-sub">
              {latest ? `ultima il ${formatDay(latest.measuredAt)}` : `negli ultimi ${periodLabel}`}
            </span>
          </div>
        </div>

        <TargetsCard session={session} onUnauthorized={onUnauthorized} dataVersion={dataVersion} />
        <CoachCard session={session} onUnauthorized={onUnauthorized} />
        <CoachChat session={session} onUnauthorized={onUnauthorized} />

        <section className="card" aria-labelledby="chart-title">
          <div className="card-head">
            <h3 id="chart-title">Peso</h3>
            <span className="card-sub">kg · ultimi {periodLabel}</span>
          </div>
          {measurements === null ? (
            <div className="chart-empty">Carico…</div>
          ) : points.length >= 2 ? (
            <WeightChart points={points} from={from} to={to} unit="kg" />
          ) : (
            <div className="chart-empty">
              <Activity size={30} />
              <p>{points.length === 1 ? 'Ancora una misurazione e vedrai la linea' : 'Nessun peso in questo periodo'}</p>
              <small>Aggiungi il peso dal modulo "Nuova misurazione".</small>
            </div>
          )}
        </section>

        {measurements !== null && <MeasurementHistory measurements={measurements} onDelete={handleDelete} />}
      </div>

      <aside className="side">
        <MeasurementForm onSubmit={handleAdd} />
        {children}
      </aside>
    </main>
  );
}

type TileProps = {
  icon: ReactNode;
  label: string;
  value: string | null;
  unit: string;
  trend: MetricTrend | null;
  periodLabel: string;
};

/** Le variazioni sono neutre (niente verde/rosso): se calare è un bene dipende dall'obiettivo. */
function StatTile({ icon, label, value, unit, trend, periodLabel }: TileProps) {
  const Arrow = !trend || trend.change === 0 ? Minus : trend.change < 0 ? TrendingDown : TrendingUp;
  return (
    <div className="tile">
      <span className="tile-label">{icon} {label}</span>
      <strong className="tile-value">
        {value ?? '—'} {value && <span className="unit">{unit}</span>}
      </strong>
      <span className="tile-sub">
        {trend && trend.count >= 2 ? (
          <>
            <Arrow size={14} aria-hidden="true" /> {formatChange(trend.change)} {unit} in {periodLabel}
          </>
        ) : value ? (
          `nessuna variazione in ${periodLabel}`
        ) : (
          'nessun dato'
        )}
      </span>
    </div>
  );
}
