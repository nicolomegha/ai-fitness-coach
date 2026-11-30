import { render, screen } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { ErrorBoundary } from './ErrorBoundary';

function Broken(): never {
  throw new Error('rotto');
}

describe('ErrorBoundary', () => {
  it('mostra il contenuto normale', () => {
    render(<ErrorBoundary><p>Tutto bene</p></ErrorBoundary>);
    expect(screen.getByText('Tutto bene')).toBeInTheDocument();
  });

  it('al posto di una pagina bianca mostra un messaggio con "Ricarica"', () => {
    const spy = vi.spyOn(console, 'error').mockImplementation(() => {});
    render(<ErrorBoundary><Broken /></ErrorBoundary>);
    expect(screen.getByRole('alert')).toHaveTextContent('Qualcosa è andato storto');
    expect(screen.getByRole('button', { name: /Ricarica la pagina/ })).toBeInTheDocument();
    spy.mockRestore();
  });
});
