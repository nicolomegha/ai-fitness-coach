import { act, fireEvent, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { MeasurementForm } from './MeasurementForm';
import { MeasurementHistory } from './MeasurementHistory';
import { WeightChart } from './WeightChart';
import type { Measurement } from './measurements';
import { httpError } from './test/setup';

describe('MeasurementForm', () => {
  it('chiede almeno un valore', async () => {
    const onSubmit = vi.fn();
    render(<MeasurementForm onSubmit={onSubmit} />);

    await userEvent.setup().click(screen.getByRole('button', { name: /Aggiungi/ }));

    expect(screen.getByRole('alert')).toHaveTextContent('Inserisci almeno un valore.');
    expect(onSubmit).not.toHaveBeenCalled();
  });

  it('oggi invia solo i valori compilati, senza data (la decide il server)', async () => {
    const onSubmit = vi.fn().mockResolvedValue(undefined);
    render(<MeasurementForm onSubmit={onSubmit} />);
    const user = userEvent.setup();

    await user.type(screen.getByLabelText('Peso (kg)'), '76.2');
    await user.type(screen.getByLabelText('Vita (cm)'), '86');
    await user.click(screen.getByRole('button', { name: /Aggiungi/ }));

    expect(onSubmit).toHaveBeenCalledWith({ weightKg: 76.2, waistCm: 86 });
    expect(await screen.findByRole('status')).toHaveTextContent('Misurazione salvata.');
    expect(screen.getByLabelText('Peso (kg)')).toHaveValue(null);
  });

  it('per un giorno passato invia la data a mezzogiorno locale', async () => {
    const onSubmit = vi.fn().mockResolvedValue(undefined);
    render(<MeasurementForm onSubmit={onSubmit} />);
    const user = userEvent.setup();

    fireEvent.change(screen.getByLabelText('Data'), { target: { value: '2026-11-01' } });
    await user.type(screen.getByLabelText('Peso (kg)'), '77');
    await user.click(screen.getByRole('button', { name: /Aggiungi/ }));

    expect(onSubmit).toHaveBeenCalledWith({
      measuredAt: new Date('2026-11-01T12:00:00').toISOString(),
      weightKg: 77,
    });
  });

  it('mostra un errore se il backend rifiuta i valori', async () => {
    render(<MeasurementForm onSubmit={vi.fn().mockRejectedValue(httpError(400))} />);
    const user = userEvent.setup();

    await user.type(screen.getByLabelText('Peso (kg)'), '76');
    await user.click(screen.getByRole('button', { name: /Aggiungi/ }));

    expect(await screen.findByRole('alert')).toHaveTextContent('non sono validi');
  });
});

const rows: Measurement[] = [
  { id: 'a', measuredAt: '2026-11-26T07:30:00Z', weightKg: 76.5, waistCm: null, hipCm: null, chestCm: null, createdAt: '' },
  { id: 'b', measuredAt: '2026-11-23T07:30:00Z', weightKg: 76.8, waistCm: 86.4, hipCm: null, chestCm: null, createdAt: '' },
];

describe('MeasurementHistory', () => {
  it('mostra i valori in tabella con la virgola e un trattino per quelli mancanti', () => {
    render(<MeasurementHistory measurements={rows} onDelete={vi.fn()} />);

    const cells = screen.getAllByRole('cell').map(c => c.textContent);
    expect(cells).toContain('76,5');
    expect(cells).toContain('86,4');
    expect(cells).toContain('—');
  });

  it('elimina solo dopo la conferma', async () => {
    const onDelete = vi.fn().mockResolvedValue(undefined);
    render(<MeasurementHistory measurements={rows} onDelete={onDelete} />);
    const user = userEvent.setup();

    await user.click(screen.getByRole('button', { name: 'Elimina la misurazione del 26 novembre 2026' }));
    expect(onDelete).not.toHaveBeenCalled();

    await user.click(screen.getByRole('button', { name: /Conferma eliminazione/ }));
    expect(onDelete).toHaveBeenCalledWith('a');
  });

  it('senza misurazioni lo dice', () => {
    render(<MeasurementHistory measurements={[]} onDelete={vi.fn()} />);
    expect(screen.getByText('Nessuna misurazione ancora.')).toBeInTheDocument();
  });
});

describe('WeightChart', () => {
  const day = 86_400_000;
  const to = Date.UTC(2026, 10, 27, 10);
  const points = [
    { at: to - 20 * day, value: 80 },
    { at: to - 10 * day, value: 78.5 },
    { at: to - day, value: 77.2 },
  ];

  it('descrive l\'andamento per i lettori di schermo', () => {
    render(<WeightChart points={points} from={to - 30 * day} to={to} unit="kg" />);
    expect(screen.getByRole('img')).toHaveAccessibleName(/da 80 a 77,2 kg, 3 misurazioni/);
  });

  it('da tastiera mostra il valore del punto selezionato', () => {
    render(<WeightChart points={points} from={to - 30 * day} to={to} unit="kg" />);
    const chart = screen.getByRole('img');

    act(() => chart.focus());
    fireEvent.keyDown(chart, { key: 'Home' });
    expect(screen.getByText('80 kg')).toBeInTheDocument();

    fireEvent.keyDown(chart, { key: 'ArrowRight' });
    expect(screen.getByText('78,5 kg')).toBeInTheDocument();

    fireEvent.keyDown(chart, { key: 'Escape' });
    expect(screen.queryByText('78,5 kg')).not.toBeInTheDocument();
  });
});
