import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { AxiosError, AxiosHeaders } from 'axios';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { TargetsCard } from './TargetsCard';
import { api } from './auth';
import { formatWeeklyChange, macroShares, type Targets } from './targets';

const session = { id: 'u1', email: 'a@example.test', token: 't', expiresAt: Date.now() + 3600_000 };

const targets: Targets = {
  age: 30, bmi: 24.7, bmrKcal: 1780, activityFactor: 1.35, tdeeKcal: 2400, adjustmentKcal: -480,
  calories: 1920, proteinG: 160, carbsG: 201, fatG: 53, fiberG: 27, waterMl: 2800,
  trainingSessionsPerWeek: 3, expectedWeeklyChangeKg: -0.44, notes: [],
  tdeeSource: 'FORMULA', formulaTdeeKcal: 2400, observedTdeeKcal: null, observedDays: null,
};

function conflict(error: string) {
  return new AxiosError('x', '409', undefined, undefined, {
    status: 409, statusText: '', headers: {}, config: { headers: new AxiosHeaders() }, data: { error },
  });
}

describe('TargetsCard', () => {
  beforeEach(() => vi.restoreAllMocks());

  it('mostra calorie, macronutrienti e il calcolo', async () => {
    vi.spyOn(api, 'get').mockResolvedValue({ data: { ...targets, notes: ['Nota di prova.'] } });
    render(<TargetsCard session={session} onUnauthorized={vi.fn()} />);

    expect(await screen.findByText('1920')).toBeInTheDocument();
    expect(screen.getByText(/−0,4 kg a settimana/)).toBeInTheDocument();
    expect(screen.getAllByText(/deficit di 480 kcal/).length).toBeGreaterThan(0);
    expect(screen.getByText('160 g')).toBeInTheDocument();
    expect(screen.getByText('201 g')).toBeInTheDocument();
    expect(screen.getByText('53 g')).toBeInTheDocument();
    expect(screen.getByRole('img', { name: /proteine 33%, carboidrati 42%, grassi 25%/ })).toBeInTheDocument();
    expect(screen.getByText('2,8 L')).toBeInTheDocument();
    expect(screen.getByText('Nota di prova.')).toBeInTheDocument();

    await userEvent.setup().click(screen.getByText('Come li calcoliamo'));
    expect(screen.getByText(/Mifflin-St Jeor/)).toBeVisible();
  });

  it('senza dati reali spiega quando il fabbisogno verrà corretto', async () => {
    vi.spyOn(api, 'get').mockResolvedValue({ data: targets });
    render(<TargetsCard session={session} onUnauthorized={vi.fn()} />);
    await screen.findByText('1920');
    expect(screen.queryByText(/Calcolato sui tuoi dati/)).not.toBeInTheDocument();
    await userEvent.setup().click(screen.getByText('Come li calcoliamo'));
    expect(screen.getByText(/almeno 10 giorni di diario/)).toBeVisible();
  });

  it('indica quando il fabbisogno viene dai dati reali', async () => {
    vi.spyOn(api, 'get').mockResolvedValue({
      data: { ...targets, tdeeSource: 'OBSERVED', tdeeKcal: 2600, observedTdeeKcal: 2600, observedDays: 14 },
    });
    render(<TargetsCard session={session} onUnauthorized={vi.fn()} />);

    expect(await screen.findByText('Calcolato sui tuoi dati · 14 giorni di diario')).toBeInTheDocument();
    await userEvent.setup().click(screen.getByText('Come li calcoliamo'));
    expect(screen.getByText(/il fabbisogno risulta di/)).toHaveTextContent('2600 kcal: usiamo questo.');
  });

  it('chiede di completare il profilo quando mancano sesso e attività', async () => {
    vi.spyOn(api, 'get').mockRejectedValue(conflict('PROFILE_INCOMPLETE'));
    render(<TargetsCard session={session} onUnauthorized={vi.fn()} />);
    expect(await screen.findByText(/mancano/)).toHaveTextContent('attività quotidiana');
  });

  it('senza profilo invita a compilarlo', async () => {
    vi.spyOn(api, 'get').mockRejectedValue(conflict('PROFILE_REQUIRED'));
    render(<TargetsCard session={session} onUnauthorized={vi.fn()} />);
    expect(await screen.findByText(/Compila il tuo profilo/)).toBeInTheDocument();
  });

  it('ricalcola quando cambiano i dati', async () => {
    const get = vi.spyOn(api, 'get').mockResolvedValue({ data: targets });
    const { rerender } = render(<TargetsCard session={session} onUnauthorized={vi.fn()} dataVersion={0} />);
    await screen.findByText('1920');

    get.mockResolvedValue({ data: { ...targets, calories: 2010 } });
    rerender(<TargetsCard session={session} onUnauthorized={vi.fn()} dataVersion={1} />);
    expect(await screen.findByText('2010')).toBeInTheDocument();
  });
});

describe('targets utils', () => {
  it('le percentuali dei macro sommano sempre a 100', () => {
    const s = macroShares({ proteinG: 157, carbsG: 333, fatG: 71 });
    expect(s.protein + s.carbs + s.fat).toBe(100);
  });

  it('formatta la variazione settimanale', () => {
    expect(formatWeeklyChange(-0.44)).toBe('−0,4 kg a settimana');
    expect(formatWeeklyChange(0.27)).toBe('+0,3 kg a settimana');
    expect(formatWeeklyChange(0.01)).toBe('peso stabile');
  });
});
