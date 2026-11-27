import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { ChatText } from './ChatText';

describe('ChatText', () => {
  it('mostra grassetto e corsivo senza asterischi', () => {
    const { container } = render(<ChatText text={'**Consiglio extra**: bevi *acqua* spesso.'} />);
    expect(container.textContent).toBe('Consiglio extra: bevi acqua spesso.');
    expect(screen.getByText('Consiglio extra').tagName).toBe('STRONG');
    expect(screen.getByText('acqua').tagName).toBe('EM');
  });

  it('trasforma gli elenchi puntati e numerati', () => {
    render(<ChatText text={'Procedimento:\n1. Marina il pollo\n2) Cuoci 15 min\n\n- broccoli\n* zucchine'} />);
    const lists = screen.getAllByRole('list');
    expect(lists[0].tagName).toBe('OL');
    expect(lists[0].children).toHaveLength(2);
    expect(lists[1].tagName).toBe('UL');
    expect(screen.getByText('zucchine').tagName).toBe('LI');
  });

  it('i titoli diventano righe in grassetto', () => {
    render(<ChatText text={'### **Ingredienti**\nPollo'} />);
    expect(screen.getByText('Ingredienti').tagName).toBe('STRONG');
  });

  it('non interpreta HTML: resta testo', () => {
    const { container } = render(<ChatText text={'<img src=x onerror="alert(1)"> ciao'} />);
    expect(container.querySelector('img')).toBeNull();
    expect(container.textContent).toContain('<img src=x');
  });

  it('un asterisco isolato resta com\'è', () => {
    const { container } = render(<ChatText text={'3 * 4 = 12'} />);
    expect(container.textContent).toBe('3 * 4 = 12');
  });
});
