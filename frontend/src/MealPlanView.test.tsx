import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { AxiosError, AxiosHeaders } from 'axios';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { MealPlanView } from './MealPlanView';
import { MEAL_PLAN_CHANGED, applyMeal, fetchAlternatives, fetchMealPlan, generateMealPlan, swapFood, type MealPlanState, type PlanDay } from './mealPlan';
import { isoDate } from './nutrition';

vi.mock('./mealPlan', async importOriginal => ({
  ...(await importOriginal<typeof import('./mealPlan')>()),
  fetchMealPlan: vi.fn(),
  generateMealPlan: vi.fn(),
  applyMeal: vi.fn(),
  fetchAlternatives: vi.fn(),
  swapFood: vi.fn(),
}));

const session = { id: 'u1', email: 'a@example.test', token: 't', expiresAt: Date.now() + 3600_000 };
const LABELS = ['Lunedì', 'Martedì', 'Mercoledì', 'Giovedì', 'Venerdì', 'Sabato', 'Domenica'];

function day(n: number): PlanDay {
  const oats = { name: n === 3 ? 'Riso basmati (crudo)' : "Fiocchi d'avena", grams: 50, kcal: 185, proteinG: 6.8, carbsG: 29.5, fatG: 3.5, fiberG: 5 };
  const yogurt = { name: 'Yogurt greco 0% grassi', grams: 200, kcal: 114, proteinG: 20, carbsG: 8, fatG: 0.4, fiberG: 0 };
  return {
    day: n, label: LABELS[n - 1], training: n % 2 === 1, targetKcal: 2100, targetProteinG: 130,
    meals: [
      { meal: 'BREAKFAST', name: 'Colazione', items: [oats, yogurt], totals: { kcal: 299, proteinG: 26.8, carbsG: 37.5, fatG: 3.9, fiberG: 5 } },
      { meal: 'LUNCH', name: 'Pranzo', items: [yogurt], totals: { kcal: 114, proteinG: 20, carbsG: 8, fatG: 0.4, fiberG: 0 } },
    ],
    totals: { kcal: 2080, proteinG: 128, carbsG: 250, fatG: 70, fiberG: 30 },
  };
}

const state: MealPlanState = {
  today: 3,
  plan: {
    id: 'm1', createdAt: '2026-11-30T09:00:00Z', source: 'RULES', model: 'rules-v1',
    content: { title: 'Menu settimanale di mantenimento', summary: 'Menu onnivoro da 4 pasti.', tips: ['Pesa la pasta da cruda.'],
      days: [1, 2, 3, 4, 5, 6, 7].map(day) },
  },
};

describe('MealPlanView', () => {
  beforeEach(() => vi.clearAllMocks());

  it('si apre sul giorno di oggi e mostra pasti, alimenti e totali', async () => {
    vi.mocked(fetchMealPlan).mockResolvedValue(state);
    render(<MealPlanView session={session} onUnauthorized={vi.fn()} onApplied={vi.fn()} />);

    expect(await screen.findByText('Menu settimanale di mantenimento')).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Mercoledì, allenamento, oggi' })).toHaveAttribute('aria-selected', 'true');
    expect(screen.getByText('Riso basmati (crudo)')).toBeInTheDocument();
    expect(screen.getByText(/2080 kcal su 2100/)).toBeInTheDocument();
    expect(screen.getByText('· giorno di allenamento')).toBeInTheDocument();

    await userEvent.setup().click(screen.getByRole('tab', { name: 'Martedì' }));
    expect(screen.getAllByText("Fiocchi d'avena")).toHaveLength(1);
    expect(screen.getByText('· riposo')).toBeInTheDocument();
  });

  it('aggiunge un pasto al diario di oggi', async () => {
    vi.mocked(fetchMealPlan).mockResolvedValue(state);
    vi.mocked(applyMeal).mockResolvedValue([]);
    const onApplied = vi.fn();
    render(<MealPlanView session={session} onUnauthorized={vi.fn()} onApplied={onApplied} />);
    const user = userEvent.setup();

    const breakfast = await screen.findByRole('article', { name: 'Colazione' });
    await user.click(within(breakfast).getByRole('button', { name: 'Aggiungi Colazione di Mercoledì al diario di oggi' }));

    expect(applyMeal).toHaveBeenCalledWith('t', 'm1', 3, 0, isoDate(new Date()));
    expect(onApplied).toHaveBeenCalled();
    expect(within(breakfast).getByRole('button', { name: /Colazione/ })).toHaveTextContent('Aggiunto al diario di oggi');
  });

  it('senza menu invita a crearlo e spiega gli errori', async () => {
    vi.mocked(fetchMealPlan).mockResolvedValue({ plan: null, today: 1 });
    vi.mocked(generateMealPlan)
      .mockRejectedValueOnce(new AxiosError('x', '409', undefined, undefined, {
        status: 409, statusText: '', headers: {}, config: { headers: new AxiosHeaders() }, data: { error: 'PROFILE_INCOMPLETE' },
      }))
      .mockResolvedValueOnce(state);
    render(<MealPlanView session={session} onUnauthorized={vi.fn()} onApplied={vi.fn()} />);
    const user = userEvent.setup();

    expect(await screen.findByText(/Un menu di 7 giorni/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: /Crea il mio menu/ }));
    expect(await screen.findByRole('alert')).toHaveTextContent('mancano sesso e attività quotidiana');

    await user.click(screen.getByRole('button', { name: /Crea il mio menu/ }));
    expect(await screen.findByText('Menu settimanale di mantenimento')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Nuovo menu/ })).toBeInTheDocument();
  });

  it("sostituisce un alimento con un'alternativa, nel pasto o in tutta la settimana", async () => {
    vi.mocked(fetchMealPlan).mockResolvedValue(state);
    vi.mocked(fetchAlternatives).mockResolvedValue([
      { name: "Skyr", grams: 180, kcal: 113, proteinG: 19.8, carbsG: 7.2, fatG: 0.4 },
      { name: "Fiocchi di latte", grams: 115, kcal: 113, proteinG: 12.7, carbsG: 3.5, fatG: 5.2 },
    ]);
    const swapped = structuredClone(state);
    swapped.plan!.content.days[2].meals[0].items[1] = { name: "Skyr", grams: 180, kcal: 113, proteinG: 19.8, carbsG: 7.2, fatG: 0.4, fiberG: 0 };
    vi.mocked(swapFood).mockResolvedValue(swapped);
    render(<MealPlanView session={session} onUnauthorized={vi.fn()} onApplied={vi.fn()} />);
    const user = userEvent.setup();

    const breakfast = await screen.findByRole("article", { name: "Colazione" });
    await user.click(within(breakfast).getByRole("button", { name: "Sostituisci Yogurt greco 0% grassi" }));
    expect(fetchAlternatives).toHaveBeenCalledWith("t", 3, 0, 1);
    const panel = await screen.findByRole("group", { name: "Alternative a Yogurt greco 0% grassi" });
    expect(within(panel).getByText("180 g")).toBeInTheDocument();

    await user.click(within(panel).getByRole("checkbox"));
    await user.click(within(panel).getByRole("button", { name: /Skyr/ }));

    // Tutta la settimana: giorno 0 e nessun pasto specifico.
    expect(swapFood).toHaveBeenCalledWith("t", "m1", "Yogurt greco 0% grassi", "Skyr", 0, null);
    expect(await within(breakfast).findByText("Skyr")).toBeInTheDocument();
    expect(screen.queryByRole("group", { name: /Alternative a/ })).not.toBeInTheDocument();
  });

  it("si aggiorna quando il menu cambia dalla chat", async () => {
    vi.mocked(fetchMealPlan).mockResolvedValue(state);
    render(<MealPlanView session={session} onUnauthorized={vi.fn()} onApplied={vi.fn()} />);
    await screen.findByText("Menu settimanale di mantenimento");

    const changed = structuredClone(state);
    changed.plan!.content.title = "Menu aggiornato";
    vi.mocked(fetchMealPlan).mockResolvedValue(changed);
    window.dispatchEvent(new Event(MEAL_PLAN_CHANGED));
    expect(await screen.findByText("Menu aggiornato")).toBeInTheDocument();
  });
});
