import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AuthPanel } from './AuthPanel';
import { login, register } from './auth';
import { httpError } from './test/setup';

vi.mock('./auth', async importOriginal => ({
  ...(await importOriginal<typeof import('./auth')>()),
  login: vi.fn(),
  register: vi.fn(),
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
    vi.mocked(register).mockResolvedValue(undefined);
    render(<AuthPanel onLogin={vi.fn()} />);
    const user = userEvent.setup();

    await user.click(screen.getByRole('tab', { name: 'Registrati' }));
    await user.type(screen.getByLabelText('Indirizzo email'), 'nuovo@example.test');
    await user.type(screen.getByLabelText('Password'), 'UnaPasswordLunga123!');
    await user.click(screen.getByRole('button', { name: /Crea account/ }));

    expect(await screen.findByRole('status')).toHaveTextContent('Account creato');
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
    await user.click(screen.getByRole('button', { name: /Crea account/ }));

    expect(await screen.findByRole('alert')).toHaveTextContent('già registrata');
  });

  it('mostra il messaggio ricevuto, es. sessione scaduta', () => {
    render(<AuthPanel onLogin={vi.fn()} notice="La sessione è scaduta. Accedi di nuovo." />);
    expect(screen.getByRole('status')).toHaveTextContent('La sessione è scaduta');
  });
});
