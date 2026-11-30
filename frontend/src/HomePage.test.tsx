import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { HomePage } from './HomePage';
import { fetchOverview, type Overview } from './overview';
import type { Targets } from './targets';
import { zeroScale } from './KcalWeekChart';

vi.mock('./overview', async importOriginal => ({
  ...(await importOriginal<typeof import('./overview')>()),
  fetchOverview: vi.fn(),
}));

const session = { id: 'u1', email: 'a@example.test', token: 't', expiresAt: Date.now() + 3600_000 };

const days = ['2026-11-22', '2026-11-23', '2026-11-24', '2026-11-25', '2026-11-26', '2026-11-27', '2026-11-28'];

const overview: Overview = {
  today: '2026-11-28',
  hasProfile: true,
  targets: { calories: 2000, proteinG: 150 } as Targets,
  todayNutrition: { kcal: 850, proteinG: 60, carbsG: 90, fatG: 25, fiberG: 10 },
  todayEntries: 3,
  week: {
    weekStart: '2026-11-23', weekEnd: '2026-11-29', sessionsThisWeek: 1, targetPerWeek: 3, planSessions: 3,
    completedPlanDays: [1], next: { planId: 'p1', day: 2, name: 'Full body B', focus: 'Tutto il corpo', exercises: 5 },
  },
  weight: { latestKg: 79.4, latestDate: '2026-11-28', change7dKg: -0.6 },
  days: days.map((date, i) => ({
    date,
    kcal: i === 0 ? null : 1800 + i * 50,
    proteinG: i === 0 ? null : 120,
    entries: i === 0 ? 0 : 4,
    workouts: i === 3 ? 1 : 0,
    minutes: i === 3 ? 50 : 0,
    weightKg: i === 6 ? 79.4 : null,
  })),
  loggingStreak: 6,
  coach: { summary: 'Stai perdendo peso con un ritmo graduale.', title: 'Più proteine', detail: 'In media 120 g su 150.', createdAt: '2026-11-28T08:00:00Z' },
};

describe('HomePage', () => {
  beforeEach(() => vi.clearAllMocks());

  it('riassume oggi: calorie, prossimo allenamento, peso e consiglio', async () => {
    vi.mocked(fetchOverview).mockResolvedValue(overview);
    render(<HomePage session={session} onUnauthorized={vi.fn()} onNavigate={vi.fn()} />);

    const food = await screen.findByRole('region', { name: 'Calorie di oggi' });
    expect(food).toHaveTextContent('850');
    expect(food).toHaveTextContent('ne restano 1150 · proteine 60 / 150 g');
    expect(within(food).getByRole('progressbar')).toHaveAttribute('aria-valuenow', '43');

    const workout = screen.getByRole('region', { name: 'Allenamento' });
    expect(workout).toHaveTextContent('Full body B');
    expect(workout).toHaveTextContent('sessione 2 · 5 esercizi · 1 / 3 questa settimana');

    expect(screen.getByRole('region', { name: 'Peso' })).toHaveTextContent('−0,6 kg in una settimana');
    expect(screen.getByText('Più proteine')).toBeInTheDocument();
  });

  it('mostra la settimana nel grafico e nella tabella', async () => {
    vi.mocked(fetchOverview).mockResolvedValue(overview);
    render(<HomePage session={session} onUnauthorized={vi.fn()} onNavigate={vi.fn()} />);

    const week = await screen.findByRole('region', { name: 'La tua settimana' });
    expect(within(week).getByRole('img', { name: /6 giorni registrati, da 1850 a 2100 kcal, obiettivo 2000 kcal/ })).toBeInTheDocument();
    expect(within(week).getByText('obiettivo 2000')).toBeInTheDocument();
    expect(week).toHaveTextContent('Diario: 6/7 giorni · 6 giorni di fila');
    const table = within(week).getByRole('table');
    expect(within(table).getAllByRole('row')).toHaveLength(5);
    expect(within(table).getByText('sì')).toBeInTheDocument(); // allenamento del 25

    // Tooltip con il focus da tastiera.
    await userEvent.setup().tab();
    expect(screen.getAllByLabelText(/kcal/).length).toBeGreaterThan(0);
  });

  it('i pulsanti portano alle sezioni giuste', async () => {
    vi.mocked(fetchOverview).mockResolvedValue(overview);
    const onNavigate = vi.fn();
    render(<HomePage session={session} onUnauthorized={vi.fn()} onNavigate={onNavigate} />);
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: /Apri il diario/ }));
    await user.click(screen.getByRole('button', { name: /Inizia/ }));
    await user.click(screen.getByRole('button', { name: /Vedi i progressi/ }));
    expect(onNavigate.mock.calls.map(c => c[0])).toEqual(['nutrition', 'training', 'progress']);
  });

  it('nuovo utente: invita a compilare il profilo e a creare il piano', async () => {
    vi.mocked(fetchOverview).mockResolvedValue({
      ...overview,
      hasProfile: false,
      targets: null,
      todayNutrition: { kcal: 0, proteinG: 0, carbsG: 0, fatG: 0, fiberG: 0 },
      todayEntries: 0,
      week: { ...overview.week, sessionsThisWeek: 0, targetPerWeek: null, planSessions: 0, completedPlanDays: [], next: null },
      weight: null,
      days: overview.days.map(d => ({ ...d, kcal: null, proteinG: null, entries: 0, workouts: 0, weightKg: null })),
      loggingStreak: 0,
      coach: null,
    });
    const onNavigate = vi.fn();
    render(<HomePage session={session} onUnauthorized={vi.fn()} onNavigate={onNavigate} />);

    expect(await screen.findByRole('heading', { name: 'Raccontaci di te' })).toBeInTheDocument();
    await userEvent.setup().click(screen.getByRole('button', { name: /Compila il profilo/ }));
    expect(onNavigate).toHaveBeenCalledWith('profile');
    expect(screen.getByRole('button', { name: /Aggiungi un pasto/ })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Crea il piano/ })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Registra il peso/ })).toBeInTheDocument();
    expect(screen.getByRole('img', { name: 'Nessun pasto registrato negli ultimi 7 giorni.' })).toBeInTheDocument();
  });
});

describe('zeroScale', () => {
  it('parte da zero con tacche tonde sopra il massimo', () => {
    const { max, ticks } = zeroScale(2560);
    expect(ticks[0]).toBe(0);
    expect(max).toBeGreaterThanOrEqual(2560 * 1.1);
    expect(ticks.at(-1)).toBe(max);
    expect(ticks.length).toBeGreaterThanOrEqual(3);
  });
});
