import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { AxiosError, AxiosHeaders } from 'axios';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { CoachCard } from './CoachCard';
import { fetchLatestAdvice, requestAdvice, type CoachAdviceResponse } from './coach';

vi.mock('./coach', async importOriginal => ({
  ...(await importOriginal<typeof import('./coach')>()),
  fetchLatestAdvice: vi.fn(),
  requestAdvice: vi.fn(),
}));

const session = { id: '1', email: 'a@example.test', token: 't', expiresAt: Date.now() + 3600_000 };

function backendError(status: number, data: object) {
  return new AxiosError('x', String(status), undefined, undefined, {
    status, statusText: '', headers: {}, config: { headers: new AxiosHeaders() }, data,
  });
}

function advice(overrides: Partial<CoachAdviceResponse['advice']> = {}, nextInMs = -1000): CoachAdviceResponse {
  return {
    id: 'x',
    createdAt: new Date().toISOString(),
    model: 'claude-opus-5-5',
    source: 'AI',
    nextAvailableAt: new Date(Date.now() + nextInMs).toISOString(),
    advice: {
      summary: 'Il peso scende con regolarità.',
      observations: ['−1,4 kg in tre settimane.'],
      suggestions: [{ title: 'Proteine a ogni pasto', detail: 'Aiutano a mantenere la massa muscolare.' }],
      caution: '',
      ...overrides,
    },
  };
}

describe('CoachCard', () => {
  beforeEach(() => vi.clearAllMocks());

  it('senza consigli invita a chiederne uno e mostra il risultato', async () => {
    vi.mocked(fetchLatestAdvice).mockResolvedValue(null);
    vi.mocked(requestAdvice).mockResolvedValue(advice({}, 600_000));
    render(<CoachCard session={session} onUnauthorized={vi.fn()} />);

    const button = await screen.findByRole('button', { name: /Chiedi un consiglio/ });
    await userEvent.setup().click(button);

    expect(await screen.findByText('Il peso scende con regolarità.')).toBeInTheDocument();
    expect(screen.getByText('Proteine a ogni pasto')).toBeInTheDocument();
    // Intervallo minimo: il pulsante resta disattivato fino all'ora indicata.
    expect(screen.getByRole('button', { name: /Nuovo consiglio/ })).toBeDisabled();
    expect(screen.getByText(/disponibile dalle/)).toBeInTheDocument();
  });

  it('mostra l\'avvertenza quando il coach la segnala', async () => {
    vi.mocked(fetchLatestAdvice).mockResolvedValue(advice({ caution: 'Calo rapido: parlane con un medico.' }));
    render(<CoachCard session={session} onUnauthorized={vi.fn()} />);

    expect(await screen.findByRole('note')).toHaveTextContent('Calo rapido: parlane con un medico.');
    expect(screen.getByRole('button', { name: /Nuovo consiglio/ })).toBeEnabled();
  });

  it('spiega quando il coach non è configurato sul server', async () => {
    vi.mocked(fetchLatestAdvice).mockResolvedValue(null);
    vi.mocked(requestAdvice).mockRejectedValue(backendError(503, { error: 'COACH_NOT_CONFIGURED' }));
    render(<CoachCard session={session} onUnauthorized={vi.fn()} />);

    await userEvent.setup().click(await screen.findByRole('button', { name: /Chiedi un consiglio/ }));

    expect(await screen.findByRole('status')).toHaveTextContent('non è ancora attivo');
  });

  it('chiede di completare il profilo', async () => {
    vi.mocked(fetchLatestAdvice).mockResolvedValue(null);
    vi.mocked(requestAdvice).mockRejectedValue(backendError(409, { error: 'PROFILE_REQUIRED' }));
    render(<CoachCard session={session} onUnauthorized={vi.fn()} />);

    await userEvent.setup().click(await screen.findByRole('button', { name: /Chiedi un consiglio/ }));

    expect(await screen.findByRole('status')).toHaveTextContent('Completa il profilo');
  });

  it('rispetta l\'intervallo minimo indicato dal server', async () => {
    vi.mocked(fetchLatestAdvice).mockResolvedValue(null);
    vi.mocked(requestAdvice).mockRejectedValue(backendError(429, { error: 'COACH_COOLDOWN', retryAfterSeconds: 300 }));
    render(<CoachCard session={session} onUnauthorized={vi.fn()} />);

    await userEvent.setup().click(await screen.findByRole('button', { name: /Chiedi un consiglio/ }));

    expect(await screen.findByText(/disponibile dalle/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Chiedi un consiglio/ })).toBeDisabled();
  });

  it('se il token è scaduto chiude la sessione', async () => {
    vi.mocked(fetchLatestAdvice).mockRejectedValue(backendError(401, {}));
    const onUnauthorized = vi.fn();
    render(<CoachCard session={session} onUnauthorized={onUnauthorized} />);

    await vi.waitFor(() => expect(onUnauthorized).toHaveBeenCalled());
  });
});

describe('CoachCard - origine del consiglio', () => {
  beforeEach(() => vi.clearAllMocks());

  it('indica se il consiglio è automatico o dell\'AI', async () => {
    vi.mocked(fetchLatestAdvice).mockResolvedValue({ ...advice(), source: 'RULES', model: 'rules-v1' });
    render(<CoachCard session={session} onUnauthorized={vi.fn()} />);

    expect(await screen.findByText('Automatico')).toBeInTheDocument();
    expect(screen.getByText(/Consigli automatici basati sui tuoi dati/)).toBeInTheDocument();
  });

  it('mostra il marchio AI quando risponde Claude', async () => {
    vi.mocked(fetchLatestAdvice).mockResolvedValue(advice());
    render(<CoachCard session={session} onUnauthorized={vi.fn()} />);

    expect(await screen.findByText('AI · Claude')).toBeInTheDocument();
  });
});
