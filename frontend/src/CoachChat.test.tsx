import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { AxiosError, AxiosHeaders } from 'axios';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { CoachChat } from './CoachChat';
import { sendChat } from './chat';

vi.mock('./chat', async importOriginal => ({
  ...(await importOriginal<typeof import('./chat')>()),
  sendChat: vi.fn(),
}));

const session = { id: 'u1', email: 'a@example.test', token: 't', expiresAt: Date.now() + 3600_000 };

function backendError(status: number, data: object) {
  return new AxiosError('x', String(status), undefined, undefined, {
    status, statusText: '', headers: {}, config: { headers: new AxiosHeaders() }, data,
  });
}

describe('CoachChat', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    sessionStorage.clear();
  });

  it('invia la domanda con la conversazione e mostra la risposta', async () => {
    vi.mocked(sendChat).mockResolvedValue({ reply: 'Prova 3 sessioni a settimana.', remainingToday: 29 });
    render(<CoachChat session={session} onUnauthorized={vi.fn()} />);
    const user = userEvent.setup();

    await user.type(screen.getByLabelText('Scrivi al coach'), 'Quante volte mi alleno?{Enter}');

    const log = screen.getByRole('log');
    expect(await within(log).findByText('Prova 3 sessioni a settimana.')).toBeInTheDocument();
    expect(within(log).getByText('Quante volte mi alleno?')).toBeInTheDocument();
    expect(sendChat).toHaveBeenCalledWith('t', [{ role: 'user', content: 'Quante volte mi alleno?' }]);
    expect(screen.getByText(/Messaggi rimasti oggi: 29/)).toBeInTheDocument();
    expect(screen.getByLabelText('Scrivi al coach')).toHaveValue('');
  });

  it('le domande suggerite si inviano con un clic', async () => {
    vi.mocked(sendChat).mockResolvedValue({ reply: 'Ottimo!', remainingToday: 28 });
    render(<CoachChat session={session} onUnauthorized={vi.fn()} />);

    await userEvent.setup().click(screen.getByRole('button', { name: /Come sto andando/ }));

    expect(await screen.findByText('Ottimo!')).toBeInTheDocument();
    expect(sendChat).toHaveBeenCalledWith('t', [{ role: 'user', content: 'Come sto andando rispetto al mio obiettivo?' }]);
  });

  it('Maiusc+Invio va a capo senza inviare', async () => {
    render(<CoachChat session={session} onUnauthorized={vi.fn()} />);
    await userEvent.setup().type(screen.getByLabelText('Scrivi al coach'), 'riga 1{Shift>}{Enter}{/Shift}riga 2');

    expect(sendChat).not.toHaveBeenCalled();
    expect(screen.getByLabelText('Scrivi al coach')).toHaveValue('riga 1\nriga 2');
  });

  it('se la chat non è configurata lo spiega e rimette il testo nel campo', async () => {
    vi.mocked(sendChat).mockRejectedValue(backendError(503, { error: 'CHAT_NOT_CONFIGURED' }));
    render(<CoachChat session={session} onUnauthorized={vi.fn()} />);

    await userEvent.setup().type(screen.getByLabelText('Scrivi al coach'), 'Ciao{Enter}');

    expect(await screen.findByRole('status')).toHaveTextContent('non è ancora attiva');
    expect(screen.getByLabelText('Scrivi al coach')).toHaveValue('Ciao');
    expect(within(screen.getByRole('log')).queryByText('Ciao')).not.toBeInTheDocument();
  });

  it('avvisa quando i messaggi di oggi sono finiti', async () => {
    vi.mocked(sendChat).mockRejectedValue(backendError(429, { error: 'CHAT_DAILY_LIMIT', retryAfterSeconds: 7200 }));
    render(<CoachChat session={session} onUnauthorized={vi.fn()} />);

    await userEvent.setup().type(screen.getByLabelText('Scrivi al coach'), 'Ciao{Enter}');

    expect(await screen.findByRole('status')).toHaveTextContent('tra 2 ore');
  });

  it('avvisa quando Groq è sovraccarico', async () => {
    vi.mocked(sendChat).mockRejectedValue(backendError(429, { error: 'CHAT_RATE_LIMITED', retryAfterSeconds: 8 }));
    render(<CoachChat session={session} onUnauthorized={vi.fn()} />);

    await userEvent.setup().type(screen.getByLabelText('Scrivi al coach'), 'Ciao{Enter}');

    expect(await screen.findByRole('status')).toHaveTextContent('tra 8 secondi');
  });

  it('la conversazione resta dopo un ricaricamento e si può azzerare', async () => {
    vi.mocked(sendChat).mockResolvedValue({ reply: 'Risposta', remainingToday: 29 });
    const { unmount } = render(<CoachChat session={session} onUnauthorized={vi.fn()} />);
    await userEvent.setup().type(screen.getByLabelText('Scrivi al coach'), 'Domanda{Enter}');
    await screen.findByText('Risposta');
    unmount();

    render(<CoachChat session={session} onUnauthorized={vi.fn()} />);
    expect(screen.getByText('Domanda')).toBeInTheDocument();

    await userEvent.setup().click(screen.getByRole('button', { name: /Nuova chat/ }));
    expect(screen.queryByText('Domanda')).not.toBeInTheDocument();
  });

  it('se il token è scaduto chiude la sessione', async () => {
    vi.mocked(sendChat).mockRejectedValue(backendError(401, {}));
    const onUnauthorized = vi.fn();
    render(<CoachChat session={session} onUnauthorized={onUnauthorized} />);

    await userEvent.setup().type(screen.getByLabelText('Scrivi al coach'), 'Ciao{Enter}');

    await vi.waitFor(() => expect(onUnauthorized).toHaveBeenCalled());
  });
});
