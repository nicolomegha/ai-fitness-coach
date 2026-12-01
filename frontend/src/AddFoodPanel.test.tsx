import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { AxiosError, AxiosHeaders } from 'axios';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AddFoodPanel } from './AddFoodPanel';
import { addEntry, estimateMeal, estimateMealPhoto, fetchProduct, fetchRecentFoods, photoToJpegBase64, searchFoods, type FoodItem } from './nutrition';

// Lo scanner vero usa la fotocamera: nei test un pulsante simula la lettura di un codice.
vi.mock('./BarcodeScanner', () => ({
  BarcodeScanner: ({ onDetected, onClose }: { onDetected: (c: string) => void; onClose: () => void }) => (
    <div role="dialog" aria-label="Scanner finto">
      <button type="button" onClick={() => onDetected('8076809513753')}>Leggi codice</button>
      <button type="button" onClick={onClose}>Chiudi</button>
    </div>
  ),
}));

vi.mock('./nutrition', async importOriginal => ({
  ...(await importOriginal<typeof import('./nutrition')>()),
  addEntry: vi.fn(),
  estimateMeal: vi.fn(),
  estimateMealPhoto: vi.fn(),
  photoToJpegBase64: vi.fn(),
  fetchProduct: vi.fn(),
  fetchRecentFoods: vi.fn(),
  searchFoods: vi.fn(),
}));

const session = { id: 'u1', email: 'a@example.test', token: 't', expiresAt: Date.now() + 3600_000 };

const pasta: FoodItem = {
  source: 'BASE', ref: null, name: 'Pasta di semola (cruda)', brand: null, servingGrams: 80,
  per100g: { kcal: 353, proteinG: 12.5, carbsG: 71, fatG: 1.5, fiberG: 3 }, needsDetails: false,
};
const product: FoodItem = {
  source: 'OFF', ref: '8076809513753', name: 'Pan di Stelle', brand: 'Mulino Bianco', servingGrams: null,
  per100g: null, needsDetails: true,
};

function backendError(status: number, data: object) {
  return new AxiosError('x', String(status), undefined, undefined, {
    status, statusText: '', headers: {}, config: { headers: new AxiosHeaders() }, data,
  });
}

function renderPanel(onAdded = vi.fn()) {
  render(
    <AddFoodPanel session={session} meal="LUNCH" date="2026-11-27" onAdded={onAdded} onClose={vi.fn()} onUnauthorized={vi.fn()} />,
  );
  return onAdded;
}

describe('AddFoodPanel', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(fetchRecentFoods).mockResolvedValue([]);
    vi.mocked(addEntry).mockResolvedValue({} as never);
  });

  it('cerca un alimento di base, sceglie i grammi e lo aggiunge', async () => {
    vi.mocked(searchFoods).mockResolvedValue({ base: [pasta], recent: [], products: [], productsUnavailable: false });
    const onAdded = renderPanel();
    const user = userEvent.setup();

    await user.type(screen.getByLabelText('Cerca un alimento'), 'pasta');
    await user.click(await screen.findByRole('button', { name: /Pasta di semola/ }));

    expect(screen.getByLabelText('Quantità (g)')).toHaveValue(80);
    expect(screen.getByText(/282 kcal/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Aggiungi a Pranzo' }));

    expect(addEntry).toHaveBeenCalledWith('t', {
      eatenOn: '2026-11-27', meal: 'LUNCH', name: 'Pasta di semola (cruda)', brand: null, grams: 80,
      kcal: 282.4, proteinG: 10, carbsG: 56.8, fatG: 1.2, fiberG: 2.4, source: 'BASE', sourceRef: null,
    });
    expect(onAdded).toHaveBeenCalled();
  });

  it('per i prodotti confezionati carica i valori prima di scegliere la porzione', async () => {
    vi.mocked(searchFoods).mockResolvedValue({ base: [], recent: [], products: [product], productsUnavailable: false });
    vi.mocked(fetchProduct).mockResolvedValue({
      ...product, servingGrams: 28, needsDetails: false,
      per100g: { kcal: 492, proteinG: 7.6, carbsG: 64, fatG: 21.5, fiberG: 4.4 },
    });
    renderPanel();
    const user = userEvent.setup();

    await user.type(screen.getByLabelText('Cerca un alimento'), 'pan di stelle');
    await user.click(await screen.findByRole('button', { name: /Pan di Stelle/ }));

    expect(fetchProduct).toHaveBeenCalledWith('t', '8076809513753');
    expect(await screen.findByLabelText('Quantità (g)')).toHaveValue(28);
    await user.click(screen.getByRole('button', { name: 'Aggiungi a Pranzo' }));
    expect(addEntry).toHaveBeenCalledWith('t', expect.objectContaining({ source: 'OFF', sourceRef: '8076809513753', kcal: 137.8 }));
  });

  it('segnala quando Open Food Facts non risponde ma mostra gli alimenti di base', async () => {
    vi.mocked(searchFoods).mockResolvedValue({ base: [pasta], recent: [], products: [], productsUnavailable: true });
    renderPanel();
    await userEvent.setup().type(screen.getByLabelText('Cerca un alimento'), 'pasta');
    expect(await screen.findByText(/Open Food Facts non risponde/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Pasta di semola/ })).toBeInTheDocument();
  });

  it('stima un pasto con l\'AI, permette di correggerlo e aggiunge tutto', async () => {
    vi.mocked(estimateMeal).mockResolvedValue({
      items: [
        { name: 'Pasta al pomodoro', grams: 250, kcal: 330, proteinG: 11, carbsG: 62, fatG: 5, fiberG: 4 },
        { name: 'Mela', grams: 150, kcal: 78, proteinG: 0.5, carbsG: 17, fatG: 0.3, fiberG: 3.6 },
      ],
      remainingToday: 19,
    });
    renderPanel();
    const user = userEvent.setup();

    await user.click(screen.getByRole('tab', { name: /Foto o testo/ }));
    await user.type(screen.getByLabelText('Oppure descrivi cosa hai mangiato'), 'pasta al pomodoro e una mela');
    await user.click(screen.getByRole('button', { name: /Stima con AI/ }));

    const kcal = await screen.findByLabelText('Calorie di Mela');
    await user.clear(kcal);
    await user.type(kcal, '80');
    expect(screen.getByText(/Stime rimaste oggi: 19/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Aggiungi a Pranzo' }));

    expect(addEntry).toHaveBeenCalledTimes(2);
    expect(addEntry).toHaveBeenLastCalledWith('t', expect.objectContaining({ name: 'Mela', kcal: 80, source: 'AI', grams: 150 }));
  });

  it('senza chiave Groq spiega come procedere', async () => {
    vi.mocked(estimateMeal).mockRejectedValue(backendError(503, { error: 'AI_NOT_CONFIGURED' }));
    renderPanel();
    const user = userEvent.setup();

    await user.click(screen.getByRole('tab', { name: /Foto o testo/ }));
    await user.type(screen.getByLabelText('Oppure descrivi cosa hai mangiato'), 'una mela');
    await user.click(screen.getByRole('button', { name: /Stima con AI/ }));

    expect(await screen.findByRole('alert')).toHaveTextContent('manca la chiave Groq');
  });

  it('scansiona un codice a barre e passa alla porzione del prodotto', async () => {
    vi.mocked(fetchProduct).mockResolvedValueOnce({
      source: 'OFF', ref: '8076809513753', name: 'Spaghetti n.5', brand: 'Barilla', servingGrams: 80,
      per100g: { kcal: 359, proteinG: 12, carbsG: 71, fatG: 2, fiberG: 3 }, needsDetails: false,
    }).mockResolvedValueOnce(null);
    renderPanel();
    const user = userEvent.setup();

    await user.click(screen.getByRole('button', { name: /Scansiona codice a barre/ }));
    await user.click(screen.getByRole('button', { name: 'Leggi codice' }));
    expect(fetchProduct).toHaveBeenCalledWith('t', '8076809513753');
    expect(await screen.findByText(/Spaghetti n\.5/)).toBeInTheDocument();

    // Prodotto sconosciuto: si torna alla ricerca con una spiegazione.
    await user.click(screen.getByRole('button', { name: /Indietro|Torna/ }));
    await user.click(screen.getByRole('button', { name: /Scansiona codice a barre/ }));
    await user.click(screen.getByRole('button', { name: 'Leggi codice' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('non trovato su Open Food Facts');
  });

  it('stima un pasto da una foto con una nota e mostra i valori da controllare', async () => {
    vi.mocked(photoToJpegBase64).mockResolvedValue('/9j/foto');
    vi.mocked(estimateMealPhoto).mockResolvedValue({
      items: [{ name: 'Pizza margherita', grams: 300, kcal: 800, proteinG: 30, carbsG: 100, fatG: 28, fiberG: 5 }],
      remainingToday: 18,
    });
    renderPanel();
    const user = userEvent.setup();

    await user.click(screen.getByRole('tab', { name: /Foto o testo/ }));
    const file = new File(['x'], 'pizza.jpg', { type: 'image/jpeg' });
    await user.upload(screen.getByLabelText(/Scatta o scegli una foto del piatto/), file);
    expect(await screen.findByRole('img', { name: 'Foto del pasto da stimare' })).toBeInTheDocument();
    expect(screen.getByText(/inviata a Groq per la stima e non viene salvata/)).toBeInTheDocument();

    await user.type(screen.getByLabelText('Note (facoltative)'), 'ne ho mangiata metà');
    await user.click(screen.getByRole('button', { name: /Stima dalla foto/ }));
    expect(estimateMealPhoto).toHaveBeenCalledWith('t', '/9j/foto', 'ne ho mangiata metà');
    expect(await screen.findByDisplayValue('Pizza margherita')).toBeInTheDocument();

    // Togliendo la foto si torna alla descrizione a parole.
    await user.click(screen.getByRole('button', { name: 'Togli la foto' }));
    expect(screen.getByLabelText('Oppure descrivi cosa hai mangiato')).toBeInTheDocument();
  });

  it('inserimento manuale', async () => {
    renderPanel();
    const user = userEvent.setup();

    await user.click(screen.getByRole('tab', { name: 'Manuale' }));
    const form = screen.getByRole('button', { name: 'Aggiungi a Pranzo' }).closest('form')!;
    await user.type(within(form).getByLabelText('Nome'), 'Lasagna');
    await user.type(within(form).getByLabelText('Calorie (kcal)'), '450');
    await user.type(within(form).getByLabelText('Proteine (g)'), '22');
    await user.click(screen.getByRole('button', { name: 'Aggiungi a Pranzo' }));

    expect(addEntry).toHaveBeenCalledWith('t', expect.objectContaining({
      name: 'Lasagna', kcal: 450, proteinG: 22, carbsG: 0, fatG: 0, grams: null, source: 'MANUAL',
    }));
  });
});
