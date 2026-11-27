import { describe, expect, it } from 'vitest';
import { GOALS, ageFrom, labelOf, yearsAgoIso } from './profile';
import { formatChange, formatValue } from './measurements';
import { niceScale } from './WeightChart';

describe('ageFrom', () => {
  const today = new Date(2026, 10, 27); // 27/11/2026

  it('conta gli anni compiuti', () => {
    expect(ageFrom('1996-03-14', today)).toBe(30);
  });

  it('il giorno del compleanno conta già', () => {
    expect(ageFrom('2008-11-27', today)).toBe(18);
  });

  it('il giorno prima del compleanno no', () => {
    expect(ageFrom('2008-11-28', today)).toBe(17);
  });
});

describe('yearsAgoIso', () => {
  it('restituisce una data yyyy-mm-dd', () => {
    expect(yearsAgoIso(18)).toMatch(/^\d{4}-\d{2}-\d{2}$/);
    expect(Number(yearsAgoIso(18).slice(0, 4))).toBe(new Date().getFullYear() - 18);
  });
});

describe('labelOf', () => {
  it('traduce il valore in etichetta italiana', () => {
    expect(labelOf(GOALS, 'MUSCLE_GAIN')).toBe('Aumentare massa');
  });

  it('se non lo conosce restituisce il valore', () => {
    expect(labelOf(GOALS, 'ALTRO')).toBe('ALTRO');
  });
});

describe('formattazione numeri', () => {
  it('usa la virgola decimale', () => {
    expect(formatValue(76.5)).toBe('76,5');
    expect(formatValue(77)).toBe('77');
  });

  it('mostra il segno della variazione con il vero segno meno', () => {
    expect(formatChange(-1.5)).toBe('−1,5');
    expect(formatChange(0.8)).toBe('+0,8');
    expect(formatChange(0)).toBe('0');
  });
});

describe('niceScale', () => {
  it('copre i valori con un po\' di margine e tacche rotonde', () => {
    const { min, max, ticks } = niceScale(76.5, 79.4);
    expect(min).toBeLessThan(76.5);
    expect(max).toBeGreaterThan(79.4);
    expect(ticks[0]).toBe(min);
    expect(ticks[ticks.length - 1]).toBe(max);
    expect(ticks.length).toBeGreaterThanOrEqual(3);
  });

  it('funziona anche con un solo valore', () => {
    const { min, max } = niceScale(80, 80);
    expect(min).toBeLessThan(80);
    expect(max).toBeGreaterThan(80);
  });
});
