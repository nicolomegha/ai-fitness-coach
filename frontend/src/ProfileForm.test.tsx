import { fireEvent, render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { ProfileForm } from './ProfileForm';
import { yearsAgoIso, type FitnessProfile } from './profile';

async function fillNumbers() {
  const user = userEvent.setup();
  await user.type(screen.getByLabelText('Altezza (cm)'), '182');
  await user.type(screen.getByLabelText('Peso (kg)'), '77.4');
  return user;
}

function setBirthDate(value: string) {
  fireEvent.change(screen.getByLabelText('Data di nascita'), { target: { value } });
}

const saved: FitnessProfile = {
  id: 'p1',
  heightCm: 180,
  weightKg: 76,
  birthDate: '1995-05-10',
  fitnessGoal: 'WEIGHT_LOSS',
  experienceLevel: 'ADVANCED',
  trainingDaysPerWeek: 5,
  sex: 'FEMALE',
  activityLevel: 'ACTIVE',
  dietType: 'VEGETARIAN',
  excludedFoods: ['GLUTEN'],
  mealsPerDay: 3,
  createdAt: '2026-01-01T00:00:00Z',
  updatedAt: '2026-01-01T00:00:00Z',
};

describe('ProfileForm', () => {
  it('invia i dati convertiti nel formato del backend', async () => {
    const onSubmit = vi.fn().mockResolvedValue(undefined);
    render(<ProfileForm onSubmit={onSubmit} />);

    const user = await fillNumbers();
    setBirthDate('1996-03-14');
    await user.click(screen.getByRole('radio', { name: 'Uomo' }));
    await user.click(screen.getByRole('radio', { name: /^Leggera/ }));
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
      sex: 'MALE',
      activityLevel: 'LIGHT',
      dietType: 'OMNIVORE',
      excludedFoods: [],
      mealsPerDay: 4,
    });
  });

  it('chiede di compilare tutte le scelte', async () => {
    const onSubmit = vi.fn();
    render(<ProfileForm onSubmit={onSubmit} />);

    const user = await fillNumbers();
    setBirthDate('1996-03-14');
    await user.click(screen.getByRole('button', { name: /Salva profilo/ }));

    expect(screen.getByRole('alert')).toHaveTextContent('Scegli sesso, attività quotidiana, obiettivo');
    expect(onSubmit).not.toHaveBeenCalled();
  });

  it('rifiuta i minorenni', async () => {
    const onSubmit = vi.fn();
    render(<ProfileForm onSubmit={onSubmit} />);

    const user = await fillNumbers();
    await user.click(screen.getByRole('radio', { name: 'Donna' }));
    await user.click(screen.getByRole('radio', { name: /^Sedentaria/ }));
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
    render(<ProfileForm initial={saved} onSubmit={vi.fn()} onCancel={onCancel} />);

    expect(screen.getByLabelText('Altezza (cm)')).toHaveValue(180);
    expect(screen.getByRole('radio', { name: 'Perdere peso' })).toBeChecked();
    expect(screen.getByRole('radio', { name: '5' })).toBeChecked();
    expect(screen.getByRole('radio', { name: 'Donna' })).toBeChecked();
    expect(screen.getByRole('radio', { name: /^Attiva/ })).toBeChecked();

    await userEvent.setup().click(screen.getByRole('button', { name: 'Annulla' }));
    expect(onCancel).toHaveBeenCalled();
  });

  it('un profilo vecchio senza sesso e attività va completato prima di salvare', async () => {
    const onSubmit = vi.fn().mockResolvedValue(undefined);
    render(<ProfileForm initial={{ ...saved, sex: null, activityLevel: null }} onSubmit={onSubmit} />);
    const user = userEvent.setup();

    await user.click(screen.getByRole('button', { name: /Salva modifiche/ }));
    expect(screen.getByRole('alert')).toHaveTextContent('Scegli sesso');

    await user.click(screen.getByRole('radio', { name: 'Uomo' }));
    await user.click(screen.getByRole('radio', { name: /^Molto attiva/ }));
    await user.click(screen.getByRole('button', { name: /Salva modifiche/ }));
    expect(onSubmit).toHaveBeenCalledWith(expect.objectContaining({ sex: 'MALE', activityLevel: 'VERY_ACTIVE' }));
  });

  it("preferenze alimentari: parte da quelle salvate e invia le modifiche", async () => {
    const onSubmit = vi.fn().mockResolvedValue(undefined);
    render(<ProfileForm initial={saved} onSubmit={onSubmit} />);
    const user = userEvent.setup();

    expect(screen.getByRole("radio", { name: "Vegetariana" })).toBeChecked();
    expect(screen.getByRole("checkbox", { name: "Glutine" })).toBeChecked();
    expect(screen.getByRole("group", { name: "Pasti al giorno" })).toBeInTheDocument();

    await user.click(screen.getByRole("radio", { name: "Vegana" }));
    await user.click(screen.getByRole("checkbox", { name: "Soia" }));
    await user.click(screen.getByRole("checkbox", { name: "Lattosio" }));
    await user.click(screen.getByRole("checkbox", { name: "Glutine" }));
    await user.click(screen.getByRole("radio", { name: "5 pasti" }));
    await user.click(screen.getByRole("button", { name: /Salva modifiche/ }));

    expect(onSubmit).toHaveBeenCalledWith(expect.objectContaining({
      dietType: "VEGAN", excludedFoods: ["LACTOSE", "SOY"], mealsPerDay: 5,
    }));
  });
});
