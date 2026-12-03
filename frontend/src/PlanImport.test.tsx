import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { AxiosError, AxiosHeaders } from 'axios';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { PlanImport, normalizeName } from './PlanImport';
import { readPlanImport, saveImportedPlan, type Exercise, type PlanState } from './training';

vi.mock('./training', async importOriginal => ({
  ...(await importOriginal<typeof import('./training')>()),
  readPlanImport: vi.fn(),
  saveImportedPlan: vi.fn(),
}));

const session = { id: 'u1', email: 'a@example.test', token: 't', expiresAt: Date.now() + 3600_000 };
const catalog: Exercise[] = [
  { key: 'bench-press', name: 'Panca piana con bilanciere', group: 'Petto', type: 'STRENGTH' },
  { key: 'squat', name: 'Squat con bilanciere', group: 'Gambe', type: 'STRENGTH' },
];
const saved = { plan: null, weekStart: '2026-11-30', weekEnd: '2026-12-06', sessionsThisWeek: 0, targetPerWeek: 3, completedPlanDays: [] } as PlanState;

function apiError(status: number, error: string) {
  return new AxiosError('x', String(status), undefined, undefined,
    { status, statusText: '', headers: {}, config: { headers: new AxiosHeaders() }, data: { error } });
}

function renderImport() {
  const onSaved = vi.fn();
  render(<PlanImport session={session} catalog={catalog} onSaved={onSaved} onCancel={vi.fn()} onUnauthorized={vi.fn()} />);
  return onSaved;
}

describe('caricamento della scheda della palestra', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(saveImportedPlan).mockResolvedValue(saved);
  });

  it('legge il testo con l\'AI, si corregge e si salva con le chiavi del catalogo', async () => {
    const user = userEvent.setup();
    vi.mocked(readPlanImport).mockResolvedValue({
      remainingToday: 9,
      draft: {
        title: 'Scheda ipertrofia', summary: '', tips: [],
        sessions: [{ day: 1, name: 'Giorno A', focus: 'Petto', type: 'GYM', minutes: null, exercises: [
          { exerciseKey: 'bench-press', name: 'Panca piana con bilanciere', sets: 4, reps: '8-10', restSec: 90, notes: null },
          { exerciseKey: null, name: 'Croci ai cavi', sets: 3, reps: '12', restSec: 60, notes: 'superserie' },
        ] }],
      },
    });
    const onSaved = renderImport();

    expect(screen.getByRole('button', { name: /leggi la scheda/i })).toBeDisabled();
    await user.type(screen.getByLabelText(/incolla il testo/i), 'Giorno A: panca 4x8-10, croci 3x12');
    await user.click(screen.getByRole('button', { name: /leggi la scheda/i }));
    expect(readPlanImport).toHaveBeenCalledWith('t', { text: 'Giorno A: panca 4x8-10, croci 3x12' });

    expect(await screen.findByRole('heading', { name: 'Controlla la scheda' })).toBeInTheDocument();
    expect(screen.getByText(/non è nel catalogo/i)).toBeInTheDocument();
    // Rinomina l'esercizio sconosciuto con uno del catalogo e aggiunge una seduta.
    const croci = screen.getByDisplayValue('Croci ai cavi');
    await user.clear(croci);
    await user.type(croci, 'squat con  BILANCIERE');
    expect(screen.queryByText(/non è nel catalogo/i)).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: /aggiungi seduta/i }));
    const second = screen.getAllByRole('group').find(g => within(g).queryByText('Seduta 2'))!;
    await user.type(within(second).getByLabelText(/esercizio 1 della seduta 2/i), 'Trazioni zavorrate');

    await user.click(screen.getByRole('button', { name: /salva come mio piano/i }));
    const content = vi.mocked(saveImportedPlan).mock.calls[0][1];
    expect(content.title).toBe('Scheda ipertrofia');
    expect(content.sessions.map(s => s.day)).toEqual([1, 2]);
    expect(content.sessions[0].exercises.map(e => e.exerciseKey)).toEqual(['bench-press', 'squat']);
    expect(content.sessions[1].name).toBe('Giorno B');
    expect(content.sessions[1].exercises[0]).toMatchObject({ exerciseKey: null, name: 'Trazioni zavorrate', sets: 3, reps: '10', restSec: 90 });
    expect(onSaved).toHaveBeenCalledWith(saved);
  });

  it('si può scrivere a mano senza AI, ma non vuota', async () => {
    const user = userEvent.setup();
    renderImport();
    await user.click(screen.getByRole('button', { name: /scrivila a mano/i }));
    await user.click(screen.getByRole('button', { name: /salva come mio piano/i }));
    expect(screen.getByRole('alert')).toHaveTextContent(/almeno un esercizio/i);
    expect(saveImportedPlan).not.toHaveBeenCalled();
    expect(readPlanImport).not.toHaveBeenCalled();
  });

  it('spiega gli errori e chiede il consenso AI quando manca', async () => {
    const user = userEvent.setup();
    vi.mocked(readPlanImport).mockRejectedValueOnce(apiError(422, 'PLAN_IMPORT_EMPTY')).mockRejectedValueOnce(apiError(403, 'AI_CONSENT_REQUIRED'));
    renderImport();
    await user.type(screen.getByLabelText(/incolla il testo/i), 'la mia lista della spesa');
    await user.click(screen.getByRole('button', { name: /leggi la scheda/i }));
    expect(await screen.findByRole('alert')).toHaveTextContent(/non trovo una scheda/i);

    await user.click(screen.getByRole('button', { name: /leggi la scheda/i }));
    expect(await screen.findByRole('button', { name: /attiva le funzioni ai/i })).toBeInTheDocument();
  });

  it('confronta i nomi senza maiuscole, accenti e spazi doppi', () => {
    expect(normalizeName('  Alzate  LATERALI con Manubri ')).toBe('alzate laterali con manubri');
    expect(normalizeName('Mobilità')).toBe('mobilita');
  });
});
