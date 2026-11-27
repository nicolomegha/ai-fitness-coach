import { fireEvent, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { ProfileForm } from './ProfileForm';
import { yearsAgoIso } from './profile';

async function fillNumbers() {
  const user = userEvent.setup();
  await user.type(screen.getByLabelText('Altezza (cm)'), '182');
  await user.type(screen.getByLabelText('Peso (kg)'), '77.4');
  return user;
}

function setBirthDate(value: string) {
  fireEvent.change(screen.getByLabelText('Data di nascita'), { target: { value } });
}

describe('ProfileForm', () => {
  it('invia i dati convertiti nel formato del backend', async () => {
    const onSubmit = vi.fn().mockResolvedValue(undefined);
    render(<ProfileForm onSubmit={onSubmit} />);

    const user = await fillNumbers();
    setBirthDate('1996-03-14');
    await user.click(screen.getByRole('radio', { name: 'Aumentare massa' }));
    await user.click(screen.getByRole('radio', { name: 'Principiante' }));
    await user.click(screen.getByRole('radio', { name: '3' }));
    await user.click(screen.getByRole('button', { name: /Salva profilo/ }));

    expect(onSubmit).toHaveBeenCalledWith({
      heightCm: 182,
      weightKg: 77.4,
      birthDate: '1996-03-14',
      fitnessGoal: 'MUSCLE_GAIN',
      experienceLevel: 'BEGINNER',
      trainingDaysPerWeek: 3,
    });
  });

  it('chiede di scegliere obiettivo, livello e allenamenti', async () => {
    const onSubmit = vi.fn();
    render(<ProfileForm onSubmit={onSubmit} />);

    const user = await fillNumbers();
    setBirthDate('1996-03-14');
    await user.click(screen.getByRole('button', { name: /Salva profilo/ }));

    expect(screen.getByRole('alert')).toHaveTextContent('Scegli obiettivo, livello e allenamenti');
    expect(onSubmit).not.toHaveBeenCalled();
  });

  it('rifiuta i minorenni', async () => {
    const onSubmit = vi.fn();
    render(<ProfileForm onSubmit={onSubmit} />);

    const user = await fillNumbers();
    await user.click(screen.getByRole('radio', { name: 'Mantenermi' }));
    await user.click(screen.getByRole('radio', { name: 'Intermedio' }));
    await user.click(screen.getByRole('radio', { name: '4' }));
    setBirthDate(yearsAgoIso(17));
    // Il limite "max" del campo data lo bloccherebbe nel browser: qui verifichiamo il controllo del modulo.
    fireEvent.submit(screen.getByRole('button', { name: /Salva profilo/ }).closest('form')!);

    expect(await screen.findByRole('alert')).toHaveTextContent('almeno 18 anni');
    expect(onSubmit).not.toHaveBeenCalled();
  });

  it('in modifica parte dai dati salvati e permette di annullare', async () => {
    const onCancel = vi.fn();
    render(
      <ProfileForm
        initial={{ heightCm: 180, weightKg: 76, birthDate: '1995-05-10', fitnessGoal: 'WEIGHT_LOSS', experienceLevel: 'ADVANCED', trainingDaysPerWeek: 5 }}
        onSubmit={vi.fn()}
        onCancel={onCancel}
      />,
    );

    expect(screen.getByLabelText('Altezza (cm)')).toHaveValue(180);
    expect(screen.getByRole('radio', { name: 'Perdere peso' })).toBeChecked();
    expect(screen.getByRole('radio', { name: '5' })).toBeChecked();

    await userEvent.setup().click(screen.getByRole('button', { name: 'Annulla' }));
    expect(onCancel).toHaveBeenCalled();
  });
});
