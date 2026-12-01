import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AppSection } from './AppSection';
import {
  canPromptInstall,
  currentSubscription,
  disablePush,
  enablePush,
  fetchNotificationConfig,
  isIos,
  isStandalone,
  promptInstall,
  pushSupported,
  saveReminders,
  sendTestNotification,
  type NotificationConfig,
} from './pwa';
import { httpError } from './test/setup';

vi.mock('./pwa', async importOriginal => ({
  ...(await importOriginal<typeof import('./pwa')>()),
  canPromptInstall: vi.fn(),
  currentSubscription: vi.fn(),
  disablePush: vi.fn(),
  enablePush: vi.fn(),
  fetchNotificationConfig: vi.fn(),
  isIos: vi.fn(),
  isStandalone: vi.fn(),
  promptInstall: vi.fn(),
  pushSupported: vi.fn(),
  saveReminders: vi.fn(),
  sendTestNotification: vi.fn(),
}));

const session = { id: 'u1', email: 'a@b.it', token: 't', expiresAt: Date.now() + 900_000 };
const config: NotificationConfig = {
  available: true,
  publicKey: 'BKey',
  devices: 0,
  reminders: {
    timezone: 'Europe/Rome', diaryEnabled: false, diaryTime: '21:00', workoutEnabled: false, workoutDays: [1, 3, 5],
    workoutTime: '18:30', weighEnabled: false, weighDay: 1, weighTime: '08:00',
  },
};

beforeEach(() => {
  vi.clearAllMocks();
  vi.mocked(fetchNotificationConfig).mockResolvedValue(config);
  vi.mocked(currentSubscription).mockResolvedValue(null);
  vi.mocked(pushSupported).mockReturnValue(true);
  vi.mocked(isStandalone).mockReturnValue(false);
  vi.mocked(isIos).mockReturnValue(false);
  vi.mocked(canPromptInstall).mockReturnValue(false);
  Object.defineProperty(window, 'Notification', { value: { permission: 'default' }, configurable: true });
});

describe('AppSection', () => {
  it('offre l\'installazione quando il browser la permette', async () => {
    vi.mocked(canPromptInstall).mockReturnValue(true);
    vi.mocked(promptInstall).mockResolvedValue(true);
    render(<AppSection session={session} onUnauthorized={vi.fn()} />);
    await userEvent.setup().click(screen.getByRole('button', { name: /Installa l'app/ }));
    expect(promptInstall).toHaveBeenCalled();
  });

  it('su iPhone spiega come installare e che serve per le notifiche', async () => {
    vi.mocked(isIos).mockReturnValue(true);
    vi.mocked(pushSupported).mockReturnValue(false);
    render(<AppSection session={session} onUnauthorized={vi.fn()} />);
    expect(screen.getByText(/Aggiungi alla schermata Home/)).toBeInTheDocument();
    expect(await screen.findByText(/con FormaAI installata sulla schermata Home/)).toBeInTheDocument();
  });

  it('attiva le notifiche sul dispositivo, invia la prova e salva i promemoria', async () => {
    vi.mocked(enablePush).mockResolvedValue('enabled');
    vi.mocked(sendTestNotification).mockResolvedValue(1);
    vi.mocked(saveReminders).mockImplementation(async (_t, r) => r);
    render(<AppSection session={session} onUnauthorized={vi.fn()} />);
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Attiva le notifiche su questo dispositivo' }));
    expect(enablePush).toHaveBeenCalledWith('t', 'BKey');
    expect(await screen.findByRole('status')).toHaveTextContent('Notifiche attive');

    await user.click(screen.getByRole('button', { name: 'Invia una notifica di prova' }));
    expect(await screen.findByRole('status')).toHaveTextContent('Notifica di prova inviata');

    const form = screen.getByRole('form', { name: 'Promemoria' });
    await user.click(within(form).getByRole('switch', { name: /Diario alimentare/ }));
    await user.clear(within(form).getByLabelText('Orario di Diario alimentare'));
    await user.type(within(form).getByLabelText('Orario di Diario alimentare'), '20:45');
    await user.click(within(form).getByRole('switch', { name: /Allenamento/ }));
    await user.click(within(form).getByRole('button', { name: 'mercoledì' })); // tolto
    await user.click(within(form).getByRole('button', { name: 'sabato' }));    // aggiunto
    await user.click(within(form).getByRole('button', { name: 'Salva i promemoria' }));

    expect(saveReminders).toHaveBeenCalledWith('t', expect.objectContaining({
      diaryEnabled: true, diaryTime: '20:45', workoutEnabled: true, workoutDays: [1, 5, 6], weighEnabled: false,
    }));
    expect(await screen.findByRole('status')).toHaveTextContent('Promemoria salvati');
  });

  it('si può disattivare sul dispositivo; il permesso negato è spiegato', async () => {
    vi.mocked(currentSubscription).mockResolvedValue({} as PushSubscription);
    vi.mocked(disablePush).mockResolvedValue();
    render(<AppSection session={session} onUnauthorized={vi.fn()} />);
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Disattiva su questo dispositivo' }));
    expect(disablePush).toHaveBeenCalledWith('t');
    expect(await screen.findByRole('status')).toHaveTextContent('disattivate');
  });

  it('server senza chiavi: lo dice; troppe prove: dice quanto aspettare', async () => {
    vi.mocked(fetchNotificationConfig).mockResolvedValueOnce({ ...config, available: false });
    const { unmount } = render(<AppSection session={session} onUnauthorized={vi.fn()} />);
    expect(await screen.findByText(/non sono ancora attivi su questo server/)).toBeInTheDocument();
    unmount();

    vi.mocked(currentSubscription).mockResolvedValue({} as PushSubscription);
    vi.mocked(sendTestNotification).mockRejectedValue(httpError(429, { error: 'TOO_MANY_ATTEMPTS', retryAfterSeconds: 1800 }));
    render(<AppSection session={session} onUnauthorized={vi.fn()} />);
    await userEvent.setup().click(await screen.findByRole('button', { name: 'Invia una notifica di prova' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('riprova tra 30 minuti');
  });
});
