import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ChatLauncher } from './ChatLauncher';
import { sendChat } from './chat';

vi.mock('./chat', async importOriginal => ({
  ...(await importOriginal<typeof import('./chat')>()),
  sendChat: vi.fn(),
}));

const session = { id: 'u1', email: 'a@example.test', token: 't', expiresAt: Date.now() + 3600_000 };

describe('ChatLauncher', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    sessionStorage.clear();
  });

  it('apre la chat a comparsa con il cursore nel campo di testo e la chiude con Esc', async () => {
    render(<ChatLauncher session={session} onUnauthorized={vi.fn()} />);
    const user = userEvent.setup();
    const launcher = screen.getByRole('button', { name: 'Chiedi al coach' });

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    await user.click(launcher);

    expect(screen.getByRole('dialog', { name: 'Chat con il coach' })).toBeVisible();
    expect(screen.getByLabelText('Scrivi al coach')).toHaveFocus();
    expect(launcher).toHaveAttribute('aria-expanded', 'true');

    await user.keyboard('{Escape}');
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(launcher).toHaveFocus();
  });

  it('la conversazione resta chiudendo e riaprendo il pannello', async () => {
    vi.mocked(sendChat).mockResolvedValue({ reply: 'Ciao! Come posso aiutarti?', remainingToday: 29 });
    render(<ChatLauncher session={session} onUnauthorized={vi.fn()} />);
    const user = userEvent.setup();

    await user.click(screen.getByRole('button', { name: 'Chiedi al coach' }));
    await user.type(screen.getByLabelText('Scrivi al coach'), 'Ciao{Enter}');
    expect(await screen.findByText('Ciao! Come posso aiutarti?')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Chiudi la chat' }));
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Chiedi al coach' }));
    expect(screen.getByText('Ciao! Come posso aiutarti?')).toBeVisible();
  });
});
