import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ConsentGate } from './ConsentGate';
import { PrivacySection } from './PrivacySection';
import { AiConsentPrompt } from './AiConsentPrompt';
import { deleteAccount, downloadMyData, fetchConsents, setConsent, type ConsentStatus } from './privacy';

vi.mock('./privacy', async importOriginal => ({
  ...(await importOriginal<typeof import('./privacy')>()),
  fetchConsents: vi.fn(),
  setConsent: vi.fn(),
  downloadMyData: vi.fn(),
  deleteAccount: vi.fn(),
}));

const session = { id: 'u1', email: 'a@b.it', token: 't', expiresAt: Date.now() + 3_600_000 };

function status(health: Partial<ConsentStatus['healthData']>, ai: Partial<ConsentStatus['ai']> = {}): ConsentStatus {
  const base = { granted: false, upToDate: false, version: null, at: null };
  return {
    currentVersion: '2026-12-01',
    healthData: { ...base, ...health },
    ai: { ...base, ...ai },
  };
}

function httpError(status: number) {
  return Object.assign(new Error('http'), { isAxiosError: true, response: { status, data: {} } });
}

beforeEach(() => {
  vi.mocked(setConsent).mockResolvedValue(status({ granted: true, upToDate: true }));
});

describe('ConsentGate', () => {
  it('chiede il consenso ai dati sulla salute; le funzioni AI restano facoltative', async () => {
    const onAccepted = vi.fn();
    render(<ConsentGate session={session} status={status({})} onAccepted={onAccepted} onLogout={vi.fn()} onUnauthorized={vi.fn()} />);
    const user = userEvent.setup();

    expect(screen.getByRole('heading', { name: 'Prima di continuare' })).toBeInTheDocument();
    const go = screen.getByRole('button', { name: 'Continua' });
    expect(go).toBeDisabled();

    await user.click(screen.getByRole('checkbox', { name: /dati relativi alla salute/ }));
    await user.click(go);

    expect(setConsent).toHaveBeenNthCalledWith(1, 't', 'HEALTH_DATA', true);
    expect(setConsent).toHaveBeenNthCalledWith(2, 't', 'AI_PROCESSING', false);
    expect(onAccepted).toHaveBeenCalled();
  });

  it("all'informativa cambiata lo dice e propone la scelta AI precedente", () => {
    render(
      <ConsentGate
        session={session}
        status={status({ granted: true, upToDate: false, version: '2026-01-01' }, { granted: true, upToDate: false })}
        onAccepted={vi.fn()}
        onLogout={vi.fn()}
        onUnauthorized={vi.fn()}
      />,
    );
    expect(screen.getByRole('heading', { name: "L'informativa privacy è cambiata" })).toBeInTheDocument();
    expect(screen.getByRole('checkbox', { name: /Attiva le funzioni AI/ })).toBeChecked();
    expect(screen.getByRole('checkbox', { name: /dati relativi alla salute/ })).not.toBeChecked();
  });
});

describe('PrivacySection', () => {
  it('attiva e spegne le funzioni AI e revoca il consenso con conferma', async () => {
    vi.mocked(fetchConsents).mockResolvedValue(status({ granted: true, upToDate: true, at: '2026-12-01T09:00:00Z' }));
    vi.mocked(setConsent).mockResolvedValue(status({ granted: true, upToDate: true }, { granted: true, upToDate: true }));
    const revoked = vi.fn();
    render(<PrivacySection session={session} onUnauthorized={vi.fn()} onHealthConsentRevoked={revoked} onDeleted={vi.fn()} />);
    const user = userEvent.setup();

    expect(await screen.findByText(/dato il 1 dicembre 2026/)).toBeInTheDocument();
    const ai = screen.getByRole('switch', { name: /Funzioni AI/ });
    expect(ai).not.toBeChecked();
    await user.click(ai);
    expect(setConsent).toHaveBeenCalledWith('t', 'AI_PROCESSING', true);
    expect(await screen.findByRole('switch', { name: /Funzioni AI/ })).toBeChecked();

    await user.click(screen.getByRole('button', { name: 'Revoca il consenso ai dati sulla salute' }));
    expect(revoked).not.toHaveBeenCalled();
    await user.click(within(screen.getByRole('group', { name: 'Revoca del consenso' })).getByRole('button', { name: 'Revoca' }));
    expect(setConsent).toHaveBeenCalledWith('t', 'HEALTH_DATA', false);
    expect(revoked).toHaveBeenCalled();
  });

  it('scarica i dati ed elimina l\'account solo con la password giusta', async () => {
    vi.mocked(fetchConsents).mockResolvedValue(status({ granted: true, upToDate: true }));
    vi.mocked(downloadMyData).mockResolvedValue();
    vi.mocked(deleteAccount).mockRejectedValueOnce(httpError(403)).mockResolvedValueOnce();
    const deleted = vi.fn();
    render(<PrivacySection session={session} onUnauthorized={vi.fn()} onHealthConsentRevoked={vi.fn()} onDeleted={deleted} />);
    const user = userEvent.setup();

    await user.click(screen.getByRole('button', { name: /Scarica i miei dati/ }));
    expect(downloadMyData).toHaveBeenCalledWith('t');

    await user.click(screen.getByRole('button', { name: /Elimina account/ }));
    const form = screen.getByRole('form', { name: "Eliminazione dell'account" });
    expect(form).toHaveTextContent('Non si può annullare');
    const confirm = within(form).getByRole('button', { name: 'Elimina definitivamente' });
    expect(confirm).toBeDisabled();

    await user.type(within(form).getByLabelText('Conferma con la password'), 'sbagliata');
    await user.click(confirm);
    expect(await screen.findByRole('alert')).toHaveTextContent('Password non corretta');
    expect(deleted).not.toHaveBeenCalled();

    await user.click(confirm);
    expect(deleteAccount).toHaveBeenLastCalledWith('t', 'sbagliata');
    expect(deleted).toHaveBeenCalled();
  });
});

describe('AiConsentPrompt', () => {
  it('spiega cosa va a Groq e attiva il consenso', async () => {
    const granted = vi.fn();
    render(<AiConsentPrompt session={session} feature="la chat con il coach" onGranted={granted} onUnauthorized={vi.fn()} />);
    expect(screen.getByRole('group', { name: 'Consenso alle funzioni AI' })).toHaveTextContent('Groq (USA)');
    await userEvent.setup().click(screen.getByRole('button', { name: 'Attiva le funzioni AI' }));
    expect(setConsent).toHaveBeenCalledWith('t', 'AI_PROCESSING', true);
    expect(granted).toHaveBeenCalled();
  });
});
