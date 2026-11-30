import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ChangePasswordForm, ResetPasswordPanel, VerifyEmailBanner } from './AccountSecurity';
import { changePassword, resendVerification, resetPassword } from './auth';
import { httpError } from './test/setup';

vi.mock('./auth', async importOriginal => ({
  ...(await importOriginal<typeof import('./auth')>()),
  changePassword: vi.fn(),
  resendVerification: vi.fn(),
  resetPassword: vi.fn(),
}));

const session = { id: 'u1', email: 'mario@example.test', token: 't', expiresAt: Date.now() + 900_000 };

beforeEach(() => vi.clearAllMocks());

describe('ResetPasswordPanel', () => {
  it('salva la nuova password se le due coincidono', async () => {
    vi.mocked(resetPassword).mockResolvedValue();
    const onDone = vi.fn();
    render(<ResetPasswordPanel token="abc" onDone={onDone} onCancel={vi.fn()} />);
    const user = userEvent.setup();

    await user.type(screen.getByLabelText('Nuova password'), 'NuovaPassword-2026');
    await user.type(screen.getByLabelText('Ripeti la password'), 'AltraPassword-2026');
    await user.click(screen.getByRole('button', { name: 'Salva la nuova password' }));
    expect(screen.getByRole('alert')).toHaveTextContent('non coincidono');
    expect(resetPassword).not.toHaveBeenCalled();

    await user.clear(screen.getByLabelText('Ripeti la password'));
    await user.type(screen.getByLabelText('Ripeti la password'), 'NuovaPassword-2026');
    await user.click(screen.getByRole('button', { name: 'Salva la nuova password' }));
    expect(resetPassword).toHaveBeenCalledWith('abc', 'NuovaPassword-2026');
    expect(onDone).toHaveBeenCalled();
  });

  it('spiega quando il link è scaduto', async () => {
    vi.mocked(resetPassword).mockRejectedValue(httpError(400, { error: 'INVALID_TOKEN' }));
    render(<ResetPasswordPanel token="vecchio" onDone={vi.fn()} onCancel={vi.fn()} />);
    const user = userEvent.setup();
    await user.type(screen.getByLabelText('Nuova password'), 'NuovaPassword-2026');
    await user.type(screen.getByLabelText('Ripeti la password'), 'NuovaPassword-2026');
    await user.click(screen.getByRole('button', { name: 'Salva la nuova password' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('non è valido o è scaduto');
  });
});

describe('VerifyEmailBanner', () => {
  it('invia di nuovo il link e lo conferma', async () => {
    vi.mocked(resendVerification).mockResolvedValue();
    render(<VerifyEmailBanner session={session} onUnauthorized={vi.fn()} />);
    const banner = screen.getByRole('region', { name: "Conferma dell'email" });
    expect(banner).toHaveTextContent('mario@example.test');

    await userEvent.setup().click(within(banner).getByRole('button', { name: 'Invia di nuovo' }));
    expect(resendVerification).toHaveBeenCalledWith('t');
    expect(await within(banner).findByText(/Email inviata a/)).toBeInTheDocument();
  });

  it('dice quanto aspettare dopo troppe richieste e si può nascondere', async () => {
    vi.mocked(resendVerification).mockRejectedValue(httpError(429, { error: 'TOO_MANY_ATTEMPTS', retryAfterSeconds: 3000 }));
    render(<VerifyEmailBanner session={session} onUnauthorized={vi.fn()} />);
    const user = userEvent.setup();
    await user.click(screen.getByRole('button', { name: 'Invia di nuovo' }));
    expect(await screen.findByText(/riprova tra 50 minuti/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: "Nascondi l'avviso" }));
    expect(screen.queryByRole('region', { name: "Conferma dell'email" })).not.toBeInTheDocument();
  });
});

describe('ChangePasswordForm', () => {
  it('chiede la password attuale e passa la nuova sessione', async () => {
    const next = { ...session, token: 't2' };
    vi.mocked(changePassword).mockRejectedValueOnce(httpError(403, { error: 'WRONG_PASSWORD' })).mockResolvedValueOnce(next);
    const onChanged = vi.fn();
    render(<ChangePasswordForm session={session} onChanged={onChanged} onUnauthorized={vi.fn()} />);
    const user = userEvent.setup();

    await user.click(screen.getByRole('button', { name: /Cambia password/ }));
    await user.type(screen.getByLabelText('Password attuale'), 'sbagliata');
    await user.type(screen.getByLabelText('Nuova password'), 'NuovaPassword-2026');
    await user.click(screen.getByRole('button', { name: 'Salva' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('La password attuale non è corretta');
    expect(onChanged).not.toHaveBeenCalled();

    await user.clear(screen.getByLabelText('Password attuale'));
    await user.type(screen.getByLabelText('Password attuale'), 'giusta-attuale');
    await user.click(screen.getByRole('button', { name: 'Salva' }));
    expect(changePassword).toHaveBeenLastCalledWith('t', 'giusta-attuale', 'NuovaPassword-2026');
    expect(onChanged).toHaveBeenCalledWith(next);
    expect(await screen.findByRole('status')).toHaveTextContent('altri dispositivi');
  });
});
