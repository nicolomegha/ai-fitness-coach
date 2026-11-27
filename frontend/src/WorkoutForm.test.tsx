import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { WorkoutForm } from './WorkoutForm';
import { formatSet, type Exercise } from './training';

const catalog: Exercise[] = [
  { key: 'squat', name: 'Squat con bilanciere', group: 'Gambe', type: 'STRENGTH' },
  { key: 'push-up', name: 'Piegamenti', group: 'Petto', type: 'BODYWEIGHT' },
  { key: 'running', name: 'Corsa', group: 'Cardio', type: 'CARDIO' },
  { key: 'plank', name: 'Plank', group: 'Core', type: 'CARDIO' },
];

describe('WorkoutForm', () => {
  it('aggiunge esercizi dal catalogo, copia le serie e invia il formato del backend', async () => {
    const onSubmit = vi.fn().mockResolvedValue(undefined);
    render(<WorkoutForm catalog={catalog} onSubmit={onSubmit} onCancel={vi.fn()} />);
    const user = userEvent.setup();

    await user.type(screen.getByLabelText('Nome'), 'Gambe');
    await user.type(screen.getByLabelText('Durata (min, facoltativa)'), '55');
    await user.selectOptions(screen.getByLabelText('Fatica percepita'), '7');

    await user.type(screen.getByLabelText('Aggiungi esercizio'), 'squat');
    await user.click(screen.getByRole('button', { name: /Squat con bilanciere/ }));
    await user.type(screen.getByLabelText('Ripetizioni serie 1 di Squat con bilanciere'), '8');
    await user.type(screen.getByLabelText('Kg serie 1 di Squat con bilanciere'), '62,5');
    await user.click(screen.getByRole('button', { name: 'Aggiungi serie' }));
    expect(screen.getByLabelText('Kg serie 2 di Squat con bilanciere')).toHaveValue('62,5');

    await user.type(screen.getByLabelText('Aggiungi esercizio'), 'corsa');
    await user.click(screen.getByRole('button', { name: /^Corsa/ }));
    await user.type(screen.getByLabelText('Minuti serie 1 di Corsa'), '20');
    await user.type(screen.getByLabelText('Km serie 1 di Corsa'), '3.5');

    await user.click(screen.getByRole('button', { name: /Salva allenamento/ }));

    expect(onSubmit).toHaveBeenCalledWith(expect.objectContaining({
      title: 'Gambe',
      durationMin: 55,
      perceivedEffort: 7,
      planId: null,
      planDay: null,
      sets: [
        { exerciseKey: 'squat', exerciseName: 'Squat con bilanciere', reps: 8, weightKg: 62.5, durationSec: null, distanceKm: null },
        { exerciseKey: 'squat', exerciseName: 'Squat con bilanciere', reps: 8, weightKg: 62.5, durationSec: null, distanceKm: null },
        { exerciseKey: 'running', exerciseName: 'Corsa', reps: null, weightKg: null, durationSec: 1200, distanceKm: 3.5 },
      ],
    }));
  });

  it('il plank si misura in secondi e gli esercizi personalizzati sono ammessi', async () => {
    const onSubmit = vi.fn().mockResolvedValue(undefined);
    render(<WorkoutForm catalog={catalog} onSubmit={onSubmit} onCancel={vi.fn()} />);
    const user = userEvent.setup();

    await user.type(screen.getByLabelText('Nome'), 'Core');
    await user.type(screen.getByLabelText('Aggiungi esercizio'), 'plank');
    await user.click(screen.getByRole('button', { name: /^Plank/ }));
    await user.type(screen.getByLabelText('Secondi serie 1 di Plank'), '45');

    await user.type(screen.getByLabelText('Aggiungi esercizio'), 'Saltelli');
    await user.click(screen.getByRole('button', { name: /Aggiungi «Saltelli»/ }));
    await user.type(screen.getByLabelText('Ripetizioni serie 1 di Saltelli'), '30');

    await user.click(screen.getByRole('button', { name: /Salva allenamento/ }));
    const sets = onSubmit.mock.calls[0][0].sets;
    expect(sets[0]).toMatchObject({ exerciseKey: 'plank', durationSec: 45 });
    expect(sets[1]).toMatchObject({ exerciseKey: null, exerciseName: 'Saltelli', reps: 30 });
  });

  it('parte dalla sessione del piano con esercizi e serie già pronti', async () => {
    const onSubmit = vi.fn().mockResolvedValue(undefined);
    render(
      <WorkoutForm
        catalog={catalog}
        fromPlan={{
          planId: 'p1',
          session: {
            day: 2, name: 'Full body B', focus: 'Tutto il corpo',
            exercises: [{ exerciseKey: 'push-up', name: 'Piegamenti', sets: 3, reps: '10-12', restSec: 60, notes: null }],
          },
        }}
        onSubmit={onSubmit}
        onCancel={vi.fn()}
      />,
    );
    const user = userEvent.setup();

    expect(screen.getByLabelText('Nome')).toHaveValue('Full body B');
    expect(screen.getByLabelText('Ripetizioni serie 3 di Piegamenti')).toHaveAttribute('placeholder', '10-12');
    await user.type(screen.getByLabelText('Ripetizioni serie 1 di Piegamenti'), '12');
    await user.click(screen.getByRole('button', { name: /Salva allenamento/ }));

    // Le serie lasciate vuote non vengono inviate.
    expect(onSubmit).toHaveBeenCalledWith(expect.objectContaining({ planId: 'p1', planDay: 2, sets: [expect.objectContaining({ reps: 12 })] }));
  });

  it('chiede almeno una serie compilata', async () => {
    const onSubmit = vi.fn();
    render(<WorkoutForm catalog={catalog} onSubmit={onSubmit} onCancel={vi.fn()} />);
    const user = userEvent.setup();
    await user.type(screen.getByLabelText('Nome'), 'Vuoto');
    await user.click(screen.getByRole('button', { name: /Salva allenamento/ }));
    expect(screen.getByRole('alert')).toHaveTextContent('almeno un esercizio');
    expect(onSubmit).not.toHaveBeenCalled();
  });

  it('mostra l\'errore del server', async () => {
    const onSubmit = vi.fn().mockRejectedValue(new Error('Non puoi registrare allenamenti in una data futura.'));
    render(<WorkoutForm catalog={catalog} onSubmit={onSubmit} onCancel={vi.fn()} />);
    const user = userEvent.setup();
    await user.type(screen.getByLabelText('Nome'), 'Gambe');
    await user.type(screen.getByLabelText('Aggiungi esercizio'), 'squat');
    await user.click(screen.getByRole('button', { name: /Squat con bilanciere/ }));
    await user.type(screen.getByLabelText('Ripetizioni serie 1 di Squat con bilanciere'), '5');
    await user.click(screen.getByRole('button', { name: /Salva allenamento/ }));
    expect(await screen.findByRole('alert')).toHaveTextContent('data futura');
  });
});

describe('formatSet', () => {
  it('descrive le serie in breve', () => {
    expect(formatSet({ reps: 8, weightKg: 62.5, durationSec: null, distanceKm: null })).toBe('8 × 62,5 kg');
    expect(formatSet({ reps: 12, weightKg: null, durationSec: null, distanceKm: null })).toBe('12 rip.');
    expect(formatSet({ reps: null, weightKg: null, durationSec: 45, distanceKm: null })).toBe('45 s');
    expect(formatSet({ reps: null, weightKg: null, durationSec: 1500, distanceKm: 5 })).toBe('25 min · 5 km');
  });
});
