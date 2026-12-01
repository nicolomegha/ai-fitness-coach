import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { CheckInCard } from './CheckInCard';
import { ShoppingListPanel } from './ShoppingListPanel';
import { fetchLatestCheckIn, fetchShoppingList, markCheckInSeen, shoppingText, type CheckInResponse, type ShoppingList } from './checkin';
import { generateMealPlan } from './mealPlan';

vi.mock('./checkin', async importOriginal => ({
  ...(await importOriginal<typeof import('./checkin')>()),
  fetchLatestCheckIn: vi.fn(),
  markCheckInSeen: vi.fn(),
  fetchShoppingList: vi.fn(),
}));
vi.mock('./mealPlan', async importOriginal => ({
  ...(await importOriginal<typeof import('./mealPlan')>()),
  generateMealPlan: vi.fn(),
}));

const session = { id: 'u1', email: 'a@b.it', token: 't', expiresAt: Date.now() + 900_000 };

const checkIn: CheckInResponse = {
  seen: false,
  createdAt: '2026-11-30T08:00:00Z',
  checkIn: {
    weekStart: '2026-11-23', weekEnd: '2026-11-29',
    weight: { avgKg: 89.6, previousAvgKg: 90.1, changeKg: -0.5, weighIns: 3, expectedChangeKg: -0.5 },
    nutrition: { daysLogged: 6, completeDays: 6, avgKcal: 2250, avgProteinG: 118, targetKcal: 2200, targetProteinG: 140, daysOnTarget: 5 },
    training: { sessions: 3, target: 4, minutes: 180 },
    targets: { calories: 2200, proteinG: 140, tdeeSource: 'OBSERVED', observedTdeeKcal: 2700, previousCalories: 2500 },
    menuOutdated: true,
    highlights: ['Obiettivo calorico aggiornato da 2.500 a 2.200 kcal: calcolato sul tuo fabbisogno reale (diario e andamento del peso).'],
    suggestions: ['Proteine in media 118 g su 140 g: aggiungi una fonte proteica a colazione o negli spuntini (yogurt greco, uova, legumi, tonno).'],
  },
};

const list: ShoppingList = {
  planId: 'm1', days: [3, 4, 5, 6, 7],
  groups: [
    { category: 'Frutta e verdura', items: [{ name: 'Zucchine', grams: 333, quantity: '340 g' }] },
    { category: 'Carne e pesce', items: [{ name: 'Petto di pollo', grams: 1050, quantity: '1,1 kg' }] },
  ],
};

beforeEach(() => {
  vi.clearAllMocks();
  localStorage.clear();
});

describe('CheckInCard', () => {
  it('si apre se nuovo, spiega cosa è cambiato e propone di rigenerare il menu', async () => {
    vi.mocked(fetchLatestCheckIn).mockResolvedValue(checkIn);
    vi.mocked(markCheckInSeen).mockResolvedValue();
    vi.mocked(generateMealPlan).mockResolvedValue({ plan: null, today: 2 });
    render(<CheckInCard session={session} onUnauthorized={vi.fn()} onOpenNutrition={vi.fn()} />);
    const user = userEvent.setup();

    const card = await screen.findByRole('region', { name: /Check-in della settimana/ });
    expect(card).toHaveTextContent('23 nov – 29 nov');
    expect(card).toHaveTextContent('89,6 kg');
    expect(card).toHaveTextContent('−0,5 kg sulla settimana prima');
    expect(card).toHaveTextContent('6/7 giorni registrati');
    expect(card).toHaveTextContent('3/4');
    expect(within(card).getByRole('list', { name: 'Cosa è andato bene' })).toHaveTextContent('da 2.500 a 2.200 kcal');
    expect(within(card).getByRole('list', { name: 'Per la prossima settimana' })).toHaveTextContent('Proteine in media 118 g');

    await user.click(within(card).getByRole('button', { name: /Rigenera il menu/ }));
    expect(generateMealPlan).toHaveBeenCalledWith('t');
    expect(await within(card).findByText(/Menu aggiornato/)).toBeInTheDocument();

    await user.click(within(card).getByRole('button', { name: 'Fatto, chiudi' }));
    expect(markCheckInSeen).toHaveBeenCalledWith('t', '2026-11-23');
    expect(within(card).queryByRole('list', { name: 'Per la prossima settimana' })).not.toBeInTheDocument();
  });

  it('già letto: compatto; senza profilo: non compare', async () => {
    vi.mocked(fetchLatestCheckIn).mockResolvedValueOnce({ ...checkIn, seen: true });
    const { unmount } = render(<CheckInCard session={session} onUnauthorized={vi.fn()} onOpenNutrition={vi.fn()} />);
    expect(await screen.findByRole('button', { name: 'Leggi il check-in' })).toBeInTheDocument();
    unmount();
    vi.mocked(fetchLatestCheckIn).mockResolvedValueOnce(null);
    render(<CheckInCard session={session} onUnauthorized={vi.fn()} onOpenNutrition={vi.fn()} />);
    await Promise.resolve();
    expect(screen.queryByRole('region')).not.toBeInTheDocument();
  });
});

describe('ShoppingListPanel', () => {
  it('parte dai giorni che restano, si spunta e si copia senza le voci prese', async () => {
    vi.mocked(fetchShoppingList).mockResolvedValue(list);
    render(<ShoppingListPanel session={session} planId="m1" today={3} onClose={vi.fn()} onUnauthorized={vi.fn()} />);
    const user = userEvent.setup();

    expect(fetchShoppingList).toHaveBeenCalledWith('t', [3, 4, 5, 6, 7]);
    expect(await screen.findByText('1,1 kg')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Lun' }));
    expect(fetchShoppingList).toHaveBeenLastCalledWith('t', [1, 3, 4, 5, 6, 7]);

    await user.click(screen.getByRole('checkbox', { name: /Zucchine/ }));
    expect(JSON.parse(localStorage.getItem('formaai.shopping.m1')!)).toEqual(['Zucchine']);
    await user.click(screen.getByRole('button', { name: /Copia la lista/ }));
    // user-event sostituisce gli appunti con una versione simulata: si legge da lì.
    expect(await navigator.clipboard.readText()).toBe('Lista della spesa – FormaAI\n\nCARNE E PESCE\n- Petto di pollo: 1,1 kg');
    expect(await screen.findByText('Copiata!')).toBeInTheDocument();
  });

  it('testo della lista per gruppi', () => {
    expect(shoppingText(list, new Set())).toBe(
      'Lista della spesa – FormaAI\n\nFRUTTA E VERDURA\n- Zucchine: 340 g\n\nCARNE E PESCE\n- Petto di pollo: 1,1 kg');
  });
});
