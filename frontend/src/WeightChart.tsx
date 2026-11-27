import React, { useEffect, useMemo, useRef, useState } from 'react';
import { formatDay, formatFullDate, formatValue } from './measurements';

export type Point = { at: number; value: number };

type Props = {
  points: Point[];
  /** Inizio del periodo mostrato (ms): l'asse X parte da qui. */
  from: number;
  to: number;
  unit: string;
  /** Inizio della descrizione per i lettori di schermo. */
  label?: string;
  /** Nome dei punti al plurale ("misurazioni", "sessioni"). */
  countNoun?: string;
};

const HEIGHT = 220;
const PAD = { top: 18, right: 18, bottom: 28, left: 40 };

/** Grafico a linea di una sola serie, con crosshair, tooltip e navigazione da tastiera. */
export function WeightChart({ points, from, to, unit, label = 'Andamento del peso', countNoun = 'misurazioni' }: Props) {
  const wrapRef = useRef<HTMLDivElement>(null);
  const [width, setWidth] = useState(600);
  const [active, setActive] = useState<number | null>(null);

  useEffect(() => {
    const el = wrapRef.current;
    if (!el) return;
    const ro = new ResizeObserver(entries => setWidth(Math.max(280, entries[0].contentRect.width)));
    ro.observe(el);
    return () => ro.disconnect();
  }, []);

  const geo = useMemo(() => {
    const values = points.map(p => p.value);
    const { min, max, ticks } = niceScale(Math.min(...values), Math.max(...values));
    const innerW = width - PAD.left - PAD.right;
    const innerH = HEIGHT - PAD.top - PAD.bottom;
    const x = (t: number) => PAD.left + ((t - from) / Math.max(1, to - from)) * innerW;
    const y = (v: number) => PAD.top + (1 - (v - min) / (max - min)) * innerH;
    const xTicks = timeTicks(from, to, width < 480 ? 3 : 5);
    return { x, y, ticks, xTicks, innerW, innerH };
  }, [points, from, to, width]);

  const path = points.map((p, i) => `${i ? 'L' : 'M'}${geo.x(p.at).toFixed(1)},${geo.y(p.value).toFixed(1)}`).join('');
  const last = points[points.length - 1];
  const shown = active !== null ? points[active] : null;

  function nearestIndex(clientX: number): number {
    const rect = wrapRef.current!.getBoundingClientRect();
    const px = clientX - rect.left;
    let best = 0;
    points.forEach((p, i) => {
      if (Math.abs(geo.x(p.at) - px) < Math.abs(geo.x(points[best].at) - px)) best = i;
    });
    return best;
  }

  function onKeyDown(e: React.KeyboardEvent) {
    if (e.key === 'ArrowLeft' || e.key === 'ArrowRight') {
      e.preventDefault();
      const step = e.key === 'ArrowRight' ? 1 : -1;
      setActive(i => Math.min(points.length - 1, Math.max(0, (i ?? points.length - 1) + (i === null ? 0 : step))));
    } else if (e.key === 'Home') {
      e.preventDefault();
      setActive(0);
    } else if (e.key === 'End') {
      e.preventDefault();
      setActive(points.length - 1);
    } else if (e.key === 'Escape') {
      setActive(null);
    }
  }

  const summary = `${label}: da ${formatValue(points[0].value)} a ${formatValue(last.value)} ${unit}, ${points.length} ${countNoun}. Usa le frecce per leggere i singoli valori.`;

  return (
    <div
      ref={wrapRef}
      className="chart"
      tabIndex={0}
      role="img"
      aria-label={summary}
      onKeyDown={onKeyDown}
      onBlur={() => setActive(null)}
      onPointerMove={e => setActive(nearestIndex(e.clientX))}
      onPointerLeave={() => setActive(null)}
    >
      <svg width={width} height={HEIGHT} aria-hidden="true">
        {geo.ticks.map(t => (
          <g key={t}>
            <line className="grid" x1={PAD.left} x2={width - PAD.right} y1={geo.y(t)} y2={geo.y(t)} />
            <text className="axis" x={PAD.left - 8} y={geo.y(t)} dy="0.32em" textAnchor="end">
              {formatValue(t)}
            </text>
          </g>
        ))}
        {geo.xTicks.map(t => (
          <text key={t} className="axis" x={geo.x(t)} y={HEIGHT - 8} textAnchor="middle">
            {formatDay(new Date(t).toISOString())}
          </text>
        ))}

        {shown && <line className="crosshair" x1={geo.x(shown.at)} x2={geo.x(shown.at)} y1={PAD.top} y2={HEIGHT - PAD.bottom} />}

        <path className="series-line" d={path} />
        {points.map((p, i) => (
          <circle
            key={p.at + '-' + i}
            className={'series-dot' + (i === active ? ' active' : '')}
            cx={geo.x(p.at)}
            cy={geo.y(p.value)}
            r={i === active ? 5.5 : 4}
          />
        ))}

        {/* Etichetta diretta solo sull'ultimo valore. */}
        {active === null && (
          <text
            className="direct-label"
            x={Math.min(geo.x(last.at), width - PAD.right)}
            // Dal lato opposto a quello da cui arriva la linea, per non sovrapporsi.
            y={geo.y(last.value) + (points[points.length - 2].value > last.value ? 22 : -14)}
            textAnchor={geo.x(last.at) > width - 60 ? 'end' : 'middle'}
          >
            {formatValue(last.value)} {unit}
          </text>
        )}
      </svg>

      {shown && (
        <div
          className="chart-tooltip"
          style={{
            left: Math.min(Math.max(geo.x(shown.at), 70), width - 70),
            top: Math.max(geo.y(shown.value) - 14, 0),
          }}
        >
          <strong>
            {formatValue(shown.value)} {unit}
          </strong>
          <span>{formatFullDate(new Date(shown.at).toISOString())}</span>
        </div>
      )}
    </div>
  );
}

/** Scala "rotonda" per l'asse Y con circa 4 tacche e un minimo di respiro sopra e sotto. */
export function niceScale(lo: number, hi: number) {
  if (lo === hi) {
    lo -= 1;
    hi += 1;
  }
  const span = hi - lo;
  const rawStep = span / 3;
  const mag = 10 ** Math.floor(Math.log10(rawStep));
  const step = [1, 2, 2.5, 5, 10].map(m => m * mag).find(s => s >= rawStep) ?? 10 * mag;
  const min = Math.floor((lo - span * 0.1) / step) * step;
  const max = Math.ceil((hi + span * 0.1) / step) * step;
  const ticks: number[] = [];
  for (let v = min; v <= max + step / 2; v += step) ticks.push(Math.round(v * 100) / 100);
  return { min, max, ticks };
}

function timeTicks(from: number, to: number, count: number): number[] {
  const step = (to - from) / (count - 1);
  return Array.from({ length: count }, (_, i) => from + i * step);
}
