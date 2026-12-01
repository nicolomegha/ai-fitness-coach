import { act, render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { WorkoutSession } from './WorkoutSession';
import { clock, lastTimeText, loadLiveSession, startSession, toWorkoutInput, type SessionPrep } from './liveSession';

const prep: SessionPrep = {
  planId: 'p1', day: 1, name: 'Full body A', sessionType: 'GYM', minutes: 60,
  exercises: [
    {
      exerciseKey: 'goblet-squat', name: 'Goblet squat', type: 'STRENGTH', sets: 2, reps: '8-12', restSec: 90, notes: null,
      last: { date: '2026-11-25', sets: [{ reps: 12, weightKg: 20, durationSec: null, distanceKm: null }, { reps: 12, weightKg: 20, durationSec: null, distanceKm: null }] },
      suggestion: { weightKg: 22.5, reps: 8, durationSec: null, text: 'Tutte le serie a 12 con 20 kg: oggi sali a 22,5 kg e riparti da 8 ripetizioni.' },
    },
    {
      exerciseKey: 'plank', name: 'Plank', type: 'CARDIO', sets: 1, reps: '30-45 s', restSec: 45, notes: null, last: null,
      suggestion: { weightKg: null, reps: null, durationSec: 30, text: 'Prima volta: tieni 30 secondi per serie.' },
    },
    {
      exerciseKey: 'cycling', name: 'Bici / cyclette', type: 'CARDIO', sets: 1, reps: '15-20 min', restSec: 0, notes: 'Ritmo moderato', last: null,
      suggestion: null,
    },
  ],
};

describe('liveSession', () => {
  it('prepara le serie con suggerimento e ultima volta', () => {
    const s = startSession(prep, 1_000);
    const [squat, plank, bike] = s.exercises;
    expect(squat.kind).toBe('weight');
    expect(squat.sets).toHaveLength(2);
    expect(squat.sets[0]).toMatchObject({ kg: '22,5', reps: '8', done: false });
    expect(squat.lastText).toBe('25 nov: 2 × 12 × 20 kg');
    expect(plank.kind).toBe('seconds');
    expect(plank.sets[0].seconds).toBe('30');
    expect(bike.kind).toBe('cardio');
    expect(bike.sets[0].minutes).toBe('15');
  });

  it('salva le serie fatte con durata, o quelle compilate se nessuna è spuntata', () => {
    const s = startSession(prep, 0);
    s.exercises[0].sets[0].done = true;
    s.exercises[0].sets[1].reps = '7';
    const input = toWorkoutInput(s, 7, 45 * 60_000);
    expect(input).toMatchObject({ title: 'Full body A', durationMin: 45, perceivedEffort: 7, planId: 'p1', planDay: 1 });
    expect(input.sets).toEqual([{ exerciseKey: 'goblet-squat', exerciseName: 'Goblet squat', reps: 8, weightKg: 22.5 }]);

    s.exercises[0].sets[0].done = false;
    const all = toWorkoutInput(s, null, 60_000);
    expect(all.sets).toHaveLength(4); // 2 squat + plank + bici
    expect(all.sets[2]).toEqual({ exerciseKey: 'plank', exerciseName: 'Plank', durationSec: 30 });
    expect(all.sets[3]).toEqual({ exerciseKey: 'cycling', exerciseName: 'Bici / cyclette', durationSec: 900, distanceKm: null });
  });

  it('formatta tempi e ultima volta', () => {
    expect(clock(65)).toBe('1:05');
    expect(clock(3723)).toBe('1:02:03');
    expect(lastTimeText(null)).toBeNull();
    expect(lastTimeText({ date: '2026-11-25', sets: [
      { reps: 10, weightKg: 60, durationSec: null, distanceKm: null },
      { reps: 8, weightKg: 60, durationSec: null, distanceKm: null },
    ] })).toBe('25 nov: 10 × 60 kg, 8 × 60 kg');
  });
});

describe('WorkoutSession', () => {
  beforeEach(() => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    vi.setSystemTime(new Date('2026-12-01T18:00:00'));
    localStorage.clear();
  });
  afterEach(() => vi.useRealTimers());

  it('serie spuntata: parte il recupero, si allunga o si salta; a fine recupero vibra', async () => {
    const vibrate = vi.fn();
    Object.defineProperty(navigator, 'vibrate', { value: vibrate, configurable: true });
    render(<WorkoutSession userId="u1" initial={startSession(prep)} onFinish={vi.fn()} onCancel={vi.fn()} onManual={vi.fn()} />);
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });

    expect(screen.getByText(/oggi sali a 22,5 kg/)).toBeInTheDocument();
    expect(screen.getByText('La volta scorsa: 25 nov: 2 × 12 × 20 kg')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Serie 1 di Goblet squat fatta' }));
    expect(screen.getByRole('button', { name: 'Serie 1 di Goblet squat fatta' })).toHaveAttribute('aria-pressed', 'true');
    const timer = await screen.findByRole('timer', { name: 'Recupero' });
    expect(timer).toHaveTextContent('Recupero 1:30');

    await user.click(within(timer).getByRole('button', { name: '+30 s' }));
    expect(screen.getByRole('timer')).toHaveTextContent('Recupero 2:00');
    await act(async () => vi.advanceTimersByTime(121_000));
    expect(screen.queryByRole('timer')).not.toBeInTheDocument();
    expect(vibrate).toHaveBeenCalled();

    await user.click(screen.getByRole('button', { name: 'Serie 2 di Goblet squat fatta' }));
    await user.click(within(screen.getByRole('timer')).getByRole('button', { name: 'Salta il recupero' }));
    expect(screen.queryByRole('timer')).not.toBeInTheDocument();
    // Lo stato resta sul dispositivo.
    expect(loadLiveSession('u1')!.exercises[0].sets.every(s => s.done)).toBe(true);
  });

  it('termina e salva con la fatica scelta; la sessione salvata non si riprende più', async () => {
    const onFinish = vi.fn().mockResolvedValue(undefined);
    render(<WorkoutSession userId="u1" initial={startSession(prep)} onFinish={onFinish} onCancel={vi.fn()} onManual={vi.fn()} />);
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });

    await user.clear(screen.getByLabelText('Ripetizioni serie 1 di Goblet squat'));
    await user.type(screen.getByLabelText('Ripetizioni serie 1 di Goblet squat'), '9');
    await user.click(screen.getByRole('button', { name: 'Serie 1 di Goblet squat fatta' }));
    await act(async () => vi.advanceTimersByTime(40 * 60_000));
    await user.click(screen.getByRole('button', { name: /Termina/ }));
    await user.selectOptions(screen.getByLabelText(/Quanto è stato faticoso/), '8');
    await user.click(screen.getByRole('button', { name: 'Salva allenamento' }));

    expect(onFinish).toHaveBeenCalledWith(expect.objectContaining({
      title: 'Full body A', perceivedEffort: 8, durationMin: 40, planId: 'p1', planDay: 1,
      sets: [{ exerciseKey: 'goblet-squat', exerciseName: 'Goblet squat', reps: 9, weightKg: 22.5 }],
    }));
    expect(loadLiveSession('u1')).toBeNull();
  });

  it('il carico scritto in una serie passa alle successive non ancora fatte', async () => {
    const initial = startSession({ ...prep, exercises: [{ ...prep.exercises[0], sets: 3, suggestion: null, last: null }] });
    render(<WorkoutSession userId="u1" initial={initial} onFinish={vi.fn()} onCancel={vi.fn()} onManual={vi.fn()} />);
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });

    await user.click(screen.getByRole('button', { name: 'Serie 3 di Goblet squat fatta' }));
    await user.type(screen.getByLabelText('Kg serie 1 di Goblet squat'), '16');
    expect(screen.getByLabelText('Kg serie 2 di Goblet squat')).toHaveValue('16');
    expect(screen.getByLabelText('Kg serie 3 di Goblet squat')).toHaveValue(''); // già fatta: non cambia
    await user.clear(screen.getByLabelText('Kg serie 2 di Goblet squat'));
    await user.type(screen.getByLabelText('Kg serie 2 di Goblet squat'), '18');
    expect(screen.getByLabelText('Kg serie 1 di Goblet squat')).toHaveValue('16'); // le precedenti restano
  });

  it('annullare chiede conferma e cancella la sessione', async () => {
    const onCancel = vi.fn();
    render(<WorkoutSession userId="u1" initial={startSession(prep)} onFinish={vi.fn()} onCancel={onCancel} onManual={vi.fn()} />);
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    await user.click(screen.getByRole('button', { name: /Annulla sessione/ }));
    expect(onCancel).not.toHaveBeenCalled();
    await user.click(screen.getByRole('button', { name: 'Annulla la sessione' }));
    expect(onCancel).toHaveBeenCalled();
    expect(loadLiveSession('u1')).toBeNull();
  });
});
