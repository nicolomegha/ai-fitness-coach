import { useEffect, useRef, useState } from 'react';
import { fmt } from './nutrition';
import { weekdayLabel, type OverviewDay } from './overview';

/** Scala da 0 (le barre partono dalla base) con 3-4 tacche "tonde" e un po' di spazio sopra. */
export function zeroScale(hi: number) {
  const rawStep = (hi * 1.1) / 3;
  const mag = 10 ** Math.floor(Math.log10(rawStep));
  const step = [1, 2, 2.5, 5, 10].map(m => m * mag).find(s => s >= rawStep) ?? 10 * mag;
  const max = Math.ceil((hi * 1.1) / step) * step;
  const ticks: number[] = [];
  for (let v = 0; v <= max + step / 2; v += step) ticks.push(v);
  return { max, ticks };
}

type Props = {
  days: OverviewDay[];
  target: number | null;
  today: string;
};

const HEIGHT = 190;
const PAD = { top: 22, right: 10, bottom: 26, left: 40 };

/**
 * Calorie dei 7 giorni a barre, con l'obiettivo come linea tratteggiata. Una sola serie: niente legenda,
 * il titolo della scheda la nomina. Oggi è più chiaro perché la giornata è ancora in corso.
 * Tooltip al passaggio o con il focus da tastiera; la tabella sotto riporta gli stessi valori.
 */
export function KcalWeekChart({ days, target, today }: Props) {
  const wrapRef = useRef<HTMLDivElement>(null);
  const [width, setWidth] = useState(560);
  const [active, setActive] = useState<number | null>(null);

  useEffect(() => {
    const el = wrapRef.current;
    if (!el) return;
    const ro = new ResizeObserver(entries => setWidth(Math.max(260, entries[0].contentRect.width)));
    ro.observe(el);
    return () => ro.disconnect();
  }, []);

  const values = days.map(d => d.kcal ?? 0);
  const { max, ticks } = zeroScale(Math.max(...values, target ?? 0, 500));
  const innerW = width - PAD.left - PAD.right;
  const innerH = HEIGHT - PAD.top - PAD.bottom;
  const slot = innerW / days.length;
  const barW = Math.min(36, slot - 8);
  const y = (v: number) => PAD.top + (1 - v / max) * innerH;
  const logged = days.filter(d => d.kcal !== null);
  const summary = logged.length
    ? `Calorie degli ultimi 7 giorni: ${logged.length} ${logged.length === 1 ? 'giorno registrato' : 'giorni registrati'}, da ${fmt(Math.min(...logged.map(d => d.kcal!)))} a ${fmt(Math.max(...logged.map(d => d.kcal!)))} kcal${target ? `, obiettivo ${fmt(target)} kcal` : ''}.`
    : 'Nessun pasto registrato negli ultimi 7 giorni.';
  const shown = active !== null ? days[active] : null;

  return (
    <div ref={wrapRef} className="chart kcal-chart">
      <svg width={width} height={HEIGHT} role="img" aria-label={summary}>
        {ticks.map(t => (
          <g key={t}>
            <line className="grid" x1={PAD.left} x2={width - PAD.right} y1={y(t)} y2={y(t)} />
            <text className="axis" x={PAD.left - 8} y={y(t) + 4} textAnchor="end">
              {fmt(t)}
            </text>
          </g>
        ))}
        {days.map((d, i) => {
          const cx = PAD.left + slot * i + slot / 2;
          const h = d.kcal ? Math.max(2, innerH - (y(d.kcal) - PAD.top)) : 0;
          return (
            <g key={d.date}>
              {d.kcal !== null && (
                <path
                  className={`kcal-bar${d.date === today ? ' today' : ''}`}
                  d={roundedTop(cx - barW / 2, PAD.top + innerH - h, barW, h, Math.min(4, barW / 2, h))}
                />
              )}
              <text className="axis" x={cx} y={HEIGHT - 8} textAnchor="middle">
                {d.date === today ? 'oggi' : weekdayLabel(d.date)}
              </text>
              {/* Area di passaggio più grande della barra, focusabile da tastiera. */}
              <rect
                className="hit"
                x={PAD.left + slot * i}
                y={PAD.top}
                width={slot}
                height={innerH}
                tabIndex={0}
                aria-label={tooltipText(d, target, today)}
                onMouseEnter={() => setActive(i)}
                onMouseLeave={() => setActive(null)}
                onFocus={() => setActive(i)}
                onBlur={() => setActive(null)}
              />
            </g>
          );
        })}
        {target !== null && (
          <g className="target-line" aria-hidden="true">
            <line x1={PAD.left} x2={width - PAD.right} y1={y(target)} y2={y(target)} />
            <text x={width - PAD.right} y={y(target) - 6} textAnchor="end">
              obiettivo {fmt(target)}
            </text>
          </g>
        )}
      </svg>
      {shown && (
        <div
          className="chart-tooltip"
          style={{ left: PAD.left + slot * active! + slot / 2, top: shown.kcal ? y(shown.kcal) - 8 : PAD.top + innerH - 8 }}
          role="status"
        >
          <strong>{shown.kcal !== null ? `${fmt(shown.kcal)} kcal` : 'nessun pasto'}</strong>
          <span>
            {shown.date === today ? 'oggi, in corso' : weekdayLabel(shown.date)}
            {shown.kcal !== null && target ? ` · ${Math.round((shown.kcal / target) * 100)}% dell'obiettivo` : ''}
          </span>
        </div>
      )}
    </div>
  );
}

function tooltipText(d: OverviewDay, target: number | null, today: string) {
  const day = d.date === today ? 'Oggi' : weekdayLabel(d.date);
  if (d.kcal === null) return `${day}: nessun pasto registrato`;
  return `${day}: ${fmt(d.kcal)} kcal${target ? `, ${Math.round((d.kcal / target) * 100)}% dell'obiettivo` : ''}`;
}

/** Rettangolo con gli angoli superiori arrotondati: la barra resta appoggiata alla base. */
function roundedTop(x: number, y: number, w: number, h: number, r: number) {
  return `M${x},${y + h}V${y + r}Q${x},${y} ${x + r},${y}H${x + w - r}Q${x + w},${y} ${x + w},${y + r}V${y + h}Z`;
}
