import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { UserMenu } from './UserMenu';

describe('UserMenu', () => {
  it('apre il menu con email, profilo e uscita', async () => {
    const onProfile = vi.fn();
    const onLogout = vi.fn();
    render(<UserMenu email="mario@example.test" onProfile={onProfile} onLogout={onLogout} />);
    const user = userEvent.setup();

    const button = screen.getByRole('button', { name: 'Account' });
    expect(button).toHaveAttribute('aria-expanded', 'false');
    await user.click(button);

    expect(button).toHaveAttribute('aria-expanded', 'true');
    expect(screen.getByRole('menu')).toHaveTextContent('mario@example.test');
    // Il primo elemento del menu riceve il focus.
    expect(screen.getByRole('menuitem', { name: 'Il tuo profilo' })).toHaveFocus();

    await user.click(screen.getByRole('menuitem', { name: 'Il tuo profilo' }));
    expect(onProfile).toHaveBeenCalled();
    expect(screen.queryByRole('menu')).not.toBeInTheDocument();

    await user.click(button);
    await user.click(screen.getByRole('menuitem', { name: 'Esci' }));
    expect(onLogout).toHaveBeenCalled();
  });

  it('si usa da tastiera: frecce, Esc e clic fuori', async () => {
    render(
      <>
        <UserMenu email="a@example.test" onProfile={vi.fn()} onLogout={vi.fn()} />
        <p>fuori</p>
      </>,
    );
    const user = userEvent.setup();
    const button = screen.getByRole('button', { name: 'Account' });

    await user.click(button);
    await user.keyboard('{ArrowDown}');
    expect(screen.getByRole('menuitem', { name: 'Esci' })).toHaveFocus();
    await user.keyboard('{ArrowDown}');
    expect(screen.getByRole('menuitem', { name: 'Il tuo profilo' })).toHaveFocus();
    await user.keyboard('{Escape}');
    expect(screen.queryByRole('menu')).not.toBeInTheDocument();
    expect(button).toHaveFocus();

    await user.click(button);
    await user.click(screen.getByText('fuori'));
    expect(screen.queryByRole('menu')).not.toBeInTheDocument();
  });
});
