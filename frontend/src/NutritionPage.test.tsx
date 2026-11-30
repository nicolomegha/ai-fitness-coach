import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { NutritionPage } from './NutritionPage';
import { addDays, deleteEntry, fetchDay, fetchHistory, isoDate, type Day } from './nutrition';
import type { Targets } from './targets';

vi.mock('./nutrition', async importOriginal => ({
  ...(await importOriginal<typeof import('./nutrition')>()),
  fetchDay: vi.fn(),
  fetchHistory: vi.fn(),
  deleteEntry: vi.fn(),
  fetchRecentFoods: vi.fn().mockResolvedValue([]),
}));

const session = { id: 'u1', email: 'a@example.test', token: 't', expiresAt: Date.now() + 3600_000 };
const today = isoDate(new Date());

const targets = {
  calories: 2000, proteinG: 150, carbsG: 200, fatG: 60, fiberG: 28,
} as Targets;

function day(date: string, withTargets = true): Day {
  return {
    date,
    entries: [
      { id: 'e1', eatenOn: date, meal: 'LUNCH', name: 'Pasta', brand: null, grams: 80, kcal: 282.4, proteinG: 10,
        carbsG: 56.8, fatG: 1.2, fiberG: 2.4, source: 'BASE', sourceRef: null, createdAt: '' },
      { id: 'e2', eatenOn: date, meal: 'DINNER', name: 'Petto di pollo', brand: null, grams: 150, kcal: 165, proteinG: 34.5,
        carbsG: 0, fatG: 1.8, fiberG: 0, source: 'BASE', sourceRef: null, createdAt: '' },
    ],
    totals: { kcal: 447.4, proteinG: 44.5, carbsG: 56.8, fatG: 3, fiberG: 2.4 },
    targets: withTargets ? targets : null,
  };
}

describe('NutritionPage', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(fetchDay).mockImplementation(async (_t, date) => day(date));
    vi.mocked(fetchHistory).mockResolvedValue({
      from: addDays(today, -6), to: today,
      days: [{ date: today, entries: 2, totals: day(today).totals }],
      averages: day(today).totals, targets,
    });
    vi.mocked(deleteEntry).mockResolvedValue();
  });

  it('mostra totali, obiettivi e pasti del giorno', async () => {
    render(<NutritionPage session={session} onUnauthorized={vi.fn()} />);

    expect(await screen.findByText('kcal mangiate')).toBeInTheDocument();
    expect(document.querySelector('.day-progress .targets-kcal')).toHaveTextContent('447');
    expect(screen.getByText('ne restano 1553')).toBeInTheDocument();
    expect(screen.getByRole('progressbar', { name: 'Calorie' })).toHaveAttribute('aria-valuenow', '22');
    expect(screen.getByRole('progressbar', { name: 'Proteine' })).toHaveAttribute('aria-valuetext', "30% dell'obiettivo");

    const lunch = screen.getByRole('region', { name: 'Pranzo' });
    expect(within(lunch).getByText('Pasta')).toBeInTheDocument();
    expect(within(lunch).getAllByText('282 kcal')).toHaveLength(2); // totale del pasto e riga
    expect(within(screen.getByRole('region', { name: 'Cena' })).getByText('Petto di pollo')).toBeInTheDocument();
    expect(within(screen.getByRole('region', { name: 'Ultimi 7 giorni' })).getByText(/Media nell'unico giorno registrato/)).toBeInTheDocument();
  });

  it('senza obiettivi invita a completare il profilo', async () => {
    vi.mocked(fetchDay).mockImplementation(async (_t, date) => day(date, false));
    render(<NutritionPage session={session} onUnauthorized={vi.fn()} />);
    expect(await screen.findByText(/Completa il tuo profilo/)).toBeInTheDocument();
    expect(screen.queryByRole('progressbar')).not.toBeInTheDocument();
  });

  it('cambia giorno con le frecce e non va nel futuro', async () => {
    render(<NutritionPage session={session} onUnauthorized={vi.fn()} />);
    const user = userEvent.setup();
    await screen.findByText('kcal mangiate');

    expect(screen.getByRole('button', { name: 'Giorno successivo' })).toBeDisabled();
    await user.click(screen.getByRole('button', { name: 'Giorno precedente' }));

    expect(fetchDay).toHaveBeenLastCalledWith('t', addDays(today, -1));
    expect(await within(screen.getByRole('group', { name: 'Giorno' })).findByText('Ieri')).toBeInTheDocument();
  });

  it('elimina un alimento in due passaggi', async () => {
    render(<NutritionPage session={session} onUnauthorized={vi.fn()} />);
    const user = userEvent.setup();
    await screen.findByText('kcal mangiate');

    await user.click(screen.getByRole('button', { name: 'Elimina Pasta' }));
    expect(deleteEntry).not.toHaveBeenCalled();
    await user.click(screen.getByRole('button', { name: 'Conferma: elimina Pasta' }));
    expect(deleteEntry).toHaveBeenCalledWith('t', 'e1');
  });

  it('apre il pannello per aggiungere al pasto scelto', async () => {
    render(<NutritionPage session={session} onUnauthorized={vi.fn()} />);
    const user = userEvent.setup();
    await screen.findByText('kcal mangiate');

    await user.click(screen.getByRole('button', { name: 'Aggiungi a colazione' }));
    expect(screen.getByRole('group', { name: 'Aggiungi a Colazione' })).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Chiudi' }));
    expect(screen.queryByRole('group', { name: 'Aggiungi a Colazione' })).not.toBeInTheDocument();
  });
});
