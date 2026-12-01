import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { AxiosError, AxiosHeaders } from 'axios';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { TrainingPage } from './TrainingPage';
import { fetchSessionPrep } from './liveSession';
import {
  createWorkout,
  deleteWorkout,
  fetchExercises,
  fetchPlan,
  fetchPreferences,
  fetchProgress,
  fetchSummary,
  fetchUsedExercises,
  fetchWorkouts,
  generatePlan,
  savePreferences,
  type PlanState,
  type TrainingPreferences,
} from './training';

vi.mock('./liveSession', async importOriginal => ({
  ...(await importOriginal<typeof import('./liveSession')>()),
  fetchSessionPrep: vi.fn(),
}));

vi.mock('./training', async importOriginal => ({
  ...(await importOriginal<typeof import('./training')>()),
  createWorkout: vi.fn(),
  deleteWorkout: vi.fn(),
  fetchExercises: vi.fn(),
  fetchPlan: vi.fn(),
  fetchProgress: vi.fn(),
  fetchSummary: vi.fn(),
  fetchUsedExercises: vi.fn(),
  fetchWorkouts: vi.fn(),
  generatePlan: vi.fn(),
  fetchPreferences: vi.fn(),
  savePreferences: vi.fn(),
}));

const gymPrefs: TrainingPreferences = {
  activities: [{ type: 'GYM', days: 3 }], otherActivity: null, equipment: ['GYM'], sessionMinutes: 60, saved: true,
};

const session = { id: 'u1', email: 'a@example.test', token: 't', expiresAt: Date.now() + 3600_000 };

const planState: PlanState = {
  plan: {
    id: 'p1', createdAt: '2026-11-27T10:00:00Z', source: 'RULES', model: 'rules-v1',
    content: {
      title: 'Piano per mantenerti in forma', summary: 'Tre sessioni.', tips: ['Riscaldati.'],
      sessions: [
        { day: 1, name: 'Full body A', focus: 'Tutto il corpo', exercises: [{ exerciseKey: 'squat', name: 'Squat con bilanciere', sets: 3, reps: '8-12', restSec: 90, notes: null }] },
        { day: 2, name: 'Full body B', focus: 'Tutto il corpo', exercises: [{ exerciseKey: 'push-up', name: 'Piegamenti', sets: 3, reps: '10', restSec: 60, notes: null }] },
      ],
    },
  },
  weekStart: '2026-11-23', weekEnd: '2026-11-29', sessionsThisWeek: 1, targetPerWeek: 3, completedPlanDays: [1],
};

const workout = {
  id: 'w1', performedOn: '2026-11-25', title: 'Full body A', durationMin: 50, perceivedEffort: 7, notes: null,
  planId: 'p1', planDay: 1, createdAt: '', totalSets: 3, volumeKg: 1440,
  exercises: [{ exerciseKey: 'squat', exerciseName: 'Squat con bilanciere', sets: [
    { reps: 8, weightKg: 60, durationSec: null, distanceKm: null },
    { reps: 8, weightKg: 60, durationSec: null, distanceKm: null },
    { reps: 8, weightKg: 60, durationSec: null, distanceKm: null },
  ] }],
};

function conflict(error: string) {
  return new AxiosError('x', '409', undefined, undefined, {
    status: 409, statusText: '', headers: {}, config: { headers: new AxiosHeaders() }, data: { error },
  });
}

describe('TrainingPage', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(fetchExercises).mockResolvedValue([
      { key: 'squat', name: 'Squat con bilanciere', group: 'Gambe', type: 'STRENGTH' },
      { key: 'push-up', name: 'Piegamenti', group: 'Petto', type: 'BODYWEIGHT' },
    ]);
    vi.mocked(fetchPlan).mockResolvedValue(planState);
    vi.mocked(fetchWorkouts).mockResolvedValue([workout]);
    vi.mocked(fetchSummary).mockResolvedValue({
      weeks: [{ weekStart: '2026-11-16', sessions: 2, minutes: 90, volumeKg: 3000 }, { weekStart: '2026-11-23', sessions: 1, minutes: 50, volumeKg: 1440 }],
      targetPerWeek: 3,
    });
    vi.mocked(fetchUsedExercises).mockResolvedValue([
      { id: 'squat', exerciseKey: 'squat', exerciseName: 'Squat con bilanciere', type: 'STRENGTH', lastDate: '2026-11-25', sessions: 2 },
    ]);
    vi.mocked(fetchProgress).mockResolvedValue({
      id: 'squat', exerciseName: 'Squat con bilanciere', type: 'STRENGTH',
      points: [
        { date: '2026-11-18', bestWeightKg: 55, bestReps: 8, estimatedOneRepMaxKg: 69.7, volumeKg: 1320, totalReps: 24, durationSec: null, distanceKm: null },
        { date: '2026-11-25', bestWeightKg: 60, bestReps: 8, estimatedOneRepMaxKg: 76, volumeKg: 1440, totalReps: 24, durationSec: null, distanceKm: null },
      ],
    });
    vi.mocked(createWorkout).mockResolvedValue(workout);
    vi.mocked(deleteWorkout).mockResolvedValue();
    vi.mocked(fetchPreferences).mockResolvedValue(gymPrefs);
  });

  it('mostra settimana, sessioni del piano, storico e progressi', async () => {
    render(<TrainingPage session={session} onUnauthorized={vi.fn()} />);

    const week = await screen.findByRole('region', { name: 'Questa settimana' });
    expect(within(week).getByText('ne mancano 2')).toBeInTheDocument();
    expect(within(week).getByText('fatta questa settimana')).toBeInTheDocument();
    expect(within(week).getByRole('button', { name: /Ripeti/ })).toBeInTheDocument();

    expect(screen.getByText('Piano per mantenerti in forma')).toBeInTheDocument();
    expect(screen.getByText(/1440 kg sollevati/)).toBeInTheDocument();
    expect(await screen.findByRole('img', { name: /Massimale stimato di Squat con bilanciere: da 69,7 a 76 kg/ })).toBeInTheDocument();
    expect(within(screen.getByRole('region', { name: 'Ultime 8 settimane' })).getAllByRole('row')).toHaveLength(3);
  });

  it('una sessione del piano apre la modalità allenamento, che si riprende dopo un ricaricamento e si salva', async () => {
    localStorage.clear();
    vi.mocked(fetchSessionPrep).mockResolvedValue({
      planId: 'p1', day: 2, name: 'Full body B', sessionType: 'GYM', minutes: 60,
      exercises: [{ exerciseKey: 'push-up', name: 'Piegamenti', type: 'BODYWEIGHT', sets: 3, reps: '10', restSec: 60, notes: null,
        last: null, suggestion: { weightKg: null, reps: 10, durationSec: null, text: 'Prima volta: punta a 10-10 ripetizioni con buona tecnica.' } }],
    });
    const { unmount } = render(<TrainingPage session={session} onUnauthorized={vi.fn()} />);
    const user = userEvent.setup();
    const week = await screen.findByRole('region', { name: 'Questa settimana' });

    await user.click(within(week).getByRole('button', { name: /Inizia/ }));
    expect(fetchSessionPrep).toHaveBeenCalledWith('t', 'p1', 2);
    expect(await screen.findByRole('heading', { name: 'Full body B' })).toBeInTheDocument();
    expect(screen.getByLabelText('Ripetizioni serie 1 di Piegamenti')).toHaveValue('10');
    await user.click(screen.getByRole('button', { name: 'Serie 1 di Piegamenti fatta' }));

    // Ricaricando la pagina la sessione resta, con la serie segnata.
    unmount();
    render(<TrainingPage session={session} onUnauthorized={vi.fn()} />);
    expect(await screen.findByRole('button', { name: 'Serie 1 di Piegamenti fatta' })).toHaveAttribute('aria-pressed', 'true');

    await user.click(screen.getByRole('button', { name: /Termina/ }));
    await user.click(screen.getByRole('button', { name: 'Salva allenamento' }));
    expect(createWorkout).toHaveBeenCalledWith('t', expect.objectContaining({
      planId: 'p1', planDay: 2, title: 'Full body B',
      sets: [{ exerciseKey: 'push-up', exerciseName: 'Piegamenti', reps: 10 }],
    }));
    expect(await screen.findByText('Allenamento salvato.')).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: 'Full body B' })).not.toBeInTheDocument();
  });

  it('dalla modalità allenamento si può passare al modulo completo', async () => {
    localStorage.clear();
    vi.mocked(fetchSessionPrep).mockResolvedValue({ planId: 'p1', day: 2, name: 'Full body B', sessionType: null, minutes: null,
      exercises: [{ exerciseKey: 'push-up', name: 'Piegamenti', type: 'BODYWEIGHT', sets: 3, reps: '10', restSec: 60, notes: null, last: null, suggestion: null }] });
    render(<TrainingPage session={session} onUnauthorized={vi.fn()} />);
    const user = userEvent.setup();
    await user.click(within(await screen.findByRole('region', { name: 'Questa settimana' })).getByRole('button', { name: /Inizia/ }));
    await user.click(await screen.findByRole('button', { name: 'Preferisci inserire tutto a mano?' }));
    expect(screen.getByRole('heading', { name: 'Sessione 2 del piano' })).toBeInTheDocument();
  });

  it('genera un nuovo piano e spiega gli errori', async () => {
    vi.mocked(fetchPlan).mockResolvedValue({ ...planState, plan: null, completedPlanDays: [] });
    vi.mocked(generatePlan).mockRejectedValueOnce(conflict('NO_TRAINING_DAYS')).mockResolvedValueOnce(planState);
    render(<TrainingPage session={session} onUnauthorized={vi.fn()} />);
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: /Crea il mio piano/ }));
    expect(await screen.findByRole('alert')).toHaveTextContent('0 allenamenti a settimana');

    await user.click(screen.getByRole('button', { name: /Crea il mio piano/ }));
    expect(await screen.findByText('Piano per mantenerti in forma')).toBeInTheDocument();
  });

  it('la prima volta chiede che allenamento fare, anche combinato, e crea il piano su quelle scelte', async () => {
    vi.mocked(fetchPlan).mockResolvedValue({ ...planState, plan: null, completedPlanDays: [] });
    vi.mocked(fetchPreferences).mockResolvedValue({ ...gymPrefs, saved: false });
    vi.mocked(savePreferences).mockImplementation(async (_t, p) => ({ ...p, saved: true }));
    vi.mocked(generatePlan).mockResolvedValue(planState);
    render(<TrainingPage session={session} onUnauthorized={vi.fn()} />);
    const user = userEvent.setup();

    const form = await screen.findByRole('form', { name: 'Scelte di allenamento' });
    // Si parte dai valori predefiniti (palestra 3 giorni): tolgo la palestra, scelgo corsa e boxe.
    await user.click(within(form).getByRole('checkbox', { name: /Palestra con pesi/ }));
    await user.click(within(form).getByRole('checkbox', { name: /Corsa/ }));
    await user.click(within(form).getByRole('button', { name: 'Un giorno in più di Corsa' }));
    expect(within(form).getByRole('group', { name: 'Giorni di Corsa' })).toHaveTextContent('3 giorni');
    await user.click(within(form).getByRole('checkbox', { name: /Altro/ }));
    expect(within(form).getByRole('button', { name: 'Salva e crea il piano' })).toBeDisabled(); // manca l'attività
    await user.type(within(form).getByLabelText('Quale attività?'), 'boxe');
    expect(within(form).getByText(/Totale:/)).toHaveTextContent('Totale: 5 giorni a settimana');

    // Il nuoto senza piscina non si può salvare.
    await user.click(within(form).getByRole('checkbox', { name: /Nuoto/ }));
    expect(within(form).getByRole('alert')).toHaveTextContent('Nuoto richiede piscina');
    expect(within(form).getByRole('button', { name: 'Salva e crea il piano' })).toBeDisabled();
    await user.click(within(form).getByRole('checkbox', { name: /Nuoto/ }));

    await user.click(within(form).getByRole('checkbox', { name: 'Palestra attrezzata' })); // tolta: a casa
    await user.click(within(form).getByRole('checkbox', { name: 'Manubri' }));
    await user.click(within(form).getByRole('radio', { name: '45 min' }));
    await user.click(within(form).getByRole('button', { name: 'Salva e crea il piano' }));

    expect(savePreferences).toHaveBeenCalledWith('t', {
      activities: [{ type: 'RUNNING', days: 3 }, { type: 'OTHER', days: 2 }],
      otherActivity: 'boxe',
      equipment: ['DUMBBELLS'],
      sessionMinutes: 45,
    });
    expect(generatePlan).toHaveBeenCalled();
    expect(await screen.findByText('Piano per mantenerti in forma')).toBeInTheDocument();
    const summary = screen.getByRole('group', { name: 'Le tue scelte di allenamento' });
    expect(summary).toHaveTextContent('Corsa ×3');
    expect(summary).toHaveTextContent('boxe ×2');
    expect(summary).toHaveTextContent('45 min');
  });

  it('le sessioni mostrano tipo e durata', async () => {
    const mixed = structuredClone(planState);
    mixed.plan!.content.sessions[1] = { ...mixed.plan!.content.sessions[1], name: 'Corsa facile', type: 'RUNNING', minutes: 45 };
    vi.mocked(fetchPlan).mockResolvedValue(mixed);
    render(<TrainingPage session={session} onUnauthorized={vi.fn()} />);
    expect(await screen.findByText('Corsa · 45 min')).toBeInTheDocument();
  });

  it('elimina un allenamento in due passaggi', async () => {
    render(<TrainingPage session={session} onUnauthorized={vi.fn()} />);
    const user = userEvent.setup();
    await screen.findByText(/1440 kg sollevati/);

    await user.click(screen.getByRole('button', { name: 'Elimina Full body A' }));
    await user.click(screen.getByRole('button', { name: 'Conferma: elimina Full body A' }));
    expect(deleteWorkout).toHaveBeenCalledWith('t', 'w1');
  });
});
