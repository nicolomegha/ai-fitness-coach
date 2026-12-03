import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AuthPanel } from './AuthPanel';
import { login, register, requestPasswordReset } from './auth';
import { httpError } from './test/setup';

vi.mock('./auth', async importOriginal => ({
  ...(await importOriginal<typeof import('./auth')>()),
  login: vi.fn(),
  register: vi.fn(),
  requestPasswordReset: vi.fn(),
}));

const session = { id: '1', email: 'mario@example.test', token: 't', expiresAt: Date.now() + 3600_000 };

async function fill(email: string, password: string) {
  const user = userEvent.setup();
  await user.type(screen.getByLabelText('Indirizzo email'), email);
  await user.type(screen.getByLabelText('Password'), password);
  return user;
}

describe('AuthPanel', () => {
  beforeEach(() => vi.clearAllMocks());

  it('accede e passa la sessione', async () => {
    vi.mocked(login).mockResolvedValue(session);
    const onLogin = vi.fn();
    render(<AuthPanel onLogin={onLogin} />);

    const user = await fill('mario@example.test', 'UnaPasswordLunga123!');
    await user.click(screen.getByRole('button', { name: /^Accedi/ }));

    expect(login).toHaveBeenCalledWith('mario@example.test', 'UnaPasswordLunga123!');
    expect(onLogin).toHaveBeenCalledWith(session);
  });

  it('con credenziali sbagliate mostra un errore chiaro', async () => {
    vi.mocked(login).mockRejectedValue(httpError(401));
    const onLogin = vi.fn();
    render(<AuthPanel onLogin={onLogin} />);

    const user = await fill('mario@example.test', 'sbagliata');
    await user.click(screen.getByRole('button', { name: /^Accedi/ }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Email o password non corretti.');
    expect(onLogin).not.toHaveBeenCalled();
  });

  it('dopo la registrazione torna su Accedi con l\'email compilata', async () => {
    vi.mocked(register).mockResolvedValue({ id: '1', email: 'nuovo@example.test', verificationSent: true });
    render(<AuthPanel onLogin={vi.fn()} />);
    const user = userEvent.setup();

    await user.click(screen.getByRole('tab', { name: 'Registrati' }));
    await user.type(screen.getByLabelText('Indirizzo email'), 'nuovo@example.test');
    await user.type(screen.getByLabelText('Password'), 'UnaPasswordLunga123!');
    await user.click(screen.getByRole('checkbox', { name: /dati relativi alla salute/ }));
    await user.click(screen.getByRole('button', { name: /Crea account/ }));

    expect(await screen.findByRole('status')).toHaveTextContent('Account creato');
    // Consenso ai dati sulla salute sì, funzioni AI no (non spuntate).
    expect(register).toHaveBeenCalledWith('nuovo@example.test', 'UnaPasswordLunga123!', true, false);
    expect(screen.getByRole('tab', { name: 'Accedi' })).toHaveAttribute('aria-selected', 'true');
    expect(screen.getByLabelText('Indirizzo email')).toHaveValue('nuovo@example.test');
    expect(screen.getByLabelText('Password')).toHaveValue('');
  });

  it('segnala un\'email già registrata', async () => {
    vi.mocked(register).mockRejectedValue(httpError(409));
    render(<AuthPanel onLogin={vi.fn()} />);
    const user = userEvent.setup();

    await user.click(screen.getByRole('tab', { name: 'Registrati' }));
    await user.type(screen.getByLabelText('Indirizzo email'), 'esiste@example.test');
    await user.type(screen.getByLabelText('Password'), 'UnaPasswordLunga123!');
    await user.click(screen.getByRole('checkbox', { name: /dati relativi alla salute/ }));
    await user.click(screen.getByRole('button', { name: /Crea account/ }));

    expect(await screen.findByRole('alert')).toHaveTextContent('già registrata');
  });

  it('spiega che le iscrizioni sono chiuse (app per uso personale)', async () => {
    vi.mocked(register).mockRejectedValue(httpError(403, { error: 'REGISTRATION_CLOSED' }));
    render(<AuthPanel onLogin={vi.fn()} />);
    const user = userEvent.setup();

    await user.click(screen.getByRole('tab', { name: 'Registrati' }));
    await user.type(screen.getByLabelText('Indirizzo email'), 'nuovo@example.test');
    await user.type(screen.getByLabelText('Password'), 'UnaPasswordLunga123!');
    await user.click(screen.getByRole('checkbox', { name: /dati relativi alla salute/ }));
    await user.click(screen.getByRole('button', { name: /Crea account/ }));

    expect(await screen.findByRole('alert')).toHaveTextContent('iscrizioni a questa app sono chiuse');
  });

  it('senza il consenso ai dati sulla salute non si può creare l\'account', async () => {
    render(<AuthPanel onLogin={vi.fn()} />);
    const user = userEvent.setup();

    await user.click(screen.getByRole('tab', { name: 'Registrati' }));
    await user.type(screen.getByLabelText('Indirizzo email'), 'nuovo@example.test');
    await user.type(screen.getByLabelText('Password'), 'UnaPasswordLunga123!');
    const create = screen.getByRole('button', { name: /Crea account/ });
    expect(create).toBeDisabled();

    await user.click(screen.getByRole('checkbox', { name: /Attiva le funzioni AI/ }));
    expect(create).toBeDisabled();
    await user.click(screen.getByRole('checkbox', { name: /dati relativi alla salute/ }));
    expect(create).toBeEnabled();

    // L'informativa si apre sopra la pagina e si chiude con Esc.
    await user.click(screen.getAllByRole('button', { name: /informativa privacy/i })[0]);
    expect(screen.getByRole('dialog', { name: 'Informativa privacy' })).toHaveTextContent('Groq');
    await user.keyboard('{Escape}');
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('dopo troppi tentativi spiega quanto aspettare', async () => {
    vi.mocked(login).mockRejectedValue(httpError(429, { error: 'TOO_MANY_ATTEMPTS', retryAfterSeconds: 600 }));
    render(<AuthPanel onLogin={vi.fn()} />);
    const user = await fill('mario@example.test', 'sbagliata');
    await user.click(screen.getByRole('button', { name: /^Accedi/ }));
    expect(await screen.findByRole('alert')).toHaveTextContent('riprova tra 10 minuti');
  });

  it('password dimenticata: chiede l\'email e risponde sempre allo stesso modo', async () => {
    vi.mocked(requestPasswordReset).mockResolvedValue();
    render(<AuthPanel onLogin={vi.fn()} />);
    const user = userEvent.setup();

    await user.click(screen.getByRole('button', { name: 'Password dimenticata?' }));
    expect(screen.getByRole('heading', { name: 'Password dimenticata' })).toBeInTheDocument();
    expect(screen.queryByLabelText('Password')).not.toBeInTheDocument();
    await user.type(screen.getByLabelText('Indirizzo email'), 'chiunque@example.test');
    await user.click(screen.getByRole('button', { name: /Invia il link/ }));

    expect(requestPasswordReset).toHaveBeenCalledWith('chiunque@example.test');
    expect(await screen.findByRole('status')).toHaveTextContent('Se chiunque@example.test corrisponde a un account');
    await user.click(screen.getByRole('button', { name: "Torna all'accesso" }));
    expect(screen.getByRole('heading', { name: 'Accedi al tuo account' })).toBeInTheDocument();
  });

  it('mostra il messaggio ricevuto, es. sessione scaduta', () => {
    render(<AuthPanel onLogin={vi.fn()} notice="La sessione è scaduta. Accedi di nuovo." />);
    expect(screen.getByRole('status')).toHaveTextContent('La sessione è scaduta');
  });
});
