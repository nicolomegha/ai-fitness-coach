import { describe, expect, it } from 'vitest';
import { addDays, dayLabel, forPortion, nutritionErrorText, sumNutrients } from './nutrition';

describe('nutrition utils', () => {
  it('calcola i valori della porzione dai valori per 100 g', () => {
    expect(forPortion({ kcal: 353, proteinG: 12.5, carbsG: 71, fatG: 1.5, fiberG: 3 }, 80)).toEqual({
      kcal: 282.4, proteinG: 10, carbsG: 56.8, fatG: 1.2, fiberG: 2.4,
    });
    expect(forPortion({ kcal: 100, proteinG: 1, carbsG: 1, fatG: 1, fiberG: null }, 50).fiberG).toBeNull();
  });

  it('somma senza errori di arrotondamento', () => {
    const t = sumNutrients([
      { kcal: 0.1, proteinG: 0.2, carbsG: 0, fatG: 0, fiberG: null },
      { kcal: 0.2, proteinG: 0.1, carbsG: 0, fatG: 0, fiberG: 1.5 },
    ]);
    expect(t).toEqual({ kcal: 0.3, proteinG: 0.3, carbsG: 0, fatG: 0, fiberG: 1.5 });
  });

  it('sposta le date nel calendario locale', () => {
    expect(addDays('2026-03-01', -1)).toBe('2026-02-28');
    expect(addDays('2026-12-31', 1)).toBe('2027-01-01');
  });

  it('etichette dei giorni', () => {
    expect(dayLabel('2026-11-27', '2026-11-27')).toBe('Oggi');
    expect(dayLabel('2026-11-26', '2026-11-27')).toBe('Ieri');
    expect(dayLabel('2026-11-24', '2026-11-27')).toBe('martedì 24 novembre');
  });

  it('messaggi d\'errore leggibili', () => {
    expect(nutritionErrorText({ status: 503, code: 'AI_NOT_CONFIGURED' })).toContain('chiave Groq');
    expect(nutritionErrorText({ status: 429, code: 'ESTIMATE_DAILY_LIMIT', retryAfterSeconds: 7200 })).toContain('2 ore');
    expect(nutritionErrorText({})).toContain('Server non raggiungibile');
  });
});
