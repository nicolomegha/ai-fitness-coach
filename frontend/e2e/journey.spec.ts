import { expect, test, type Page } from '@playwright/test';

// Ogni test crea un utente nuovo: i test non dipendono dai dati già presenti nel database.
function newUser() {
  return {
    email: `e2e-${Date.now()}-${Math.random().toString(36).slice(2, 8)}@example.test`,
    password: 'Password-e2e-12345',
  };
}

async function register(page: Page, email: string, password: string) {
  await page.getByRole('tab', { name: 'Registrati' }).click();
  await page.getByLabel('Indirizzo email').fill(email);
  await page.getByLabel('Password', { exact: true }).fill(password);
  await page.getByRole('button', { name: /Crea account/ }).click();
  await expect(page.getByRole('status')).toContainText('Account creato');
}

async function login(page: Page, password: string) {
  // Dopo la registrazione l'email è già compilata.
  await page.getByLabel('Password', { exact: true }).fill(password);
  await page.getByRole('button', { name: /^Accedi/ }).click();
}

test('percorso completo: registrazione, onboarding, misurazioni, uscita', async ({ page }) => {
  const { email, password } = newUser();
  await page.goto('/');

  await register(page, email, password);
  await login(page, password);

  // Primo accesso: dashboard vuota e onboarding.
  await expect(page.getByRole('heading', { name: 'I tuoi progressi' })).toBeVisible();
  // Scheda consiglio e chat presenti (la chat non la usiamo: con una chiave Groq consumerebbe la quota).
  await expect(page.getByRole('region', { name: 'Il tuo coach' })).toContainText('ultimi 90 giorni');
  await expect(page.getByRole('region', { name: 'Chiedi al coach' }).getByLabel('Scrivi al coach')).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Raccontaci di te' })).toBeVisible();

  const onboarding = page.locator('form.profile-form');
  await onboarding.getByLabel('Altezza (cm)').fill('180');
  await onboarding.getByLabel('Peso (kg)').fill('80');
  await onboarding.getByLabel('Data di nascita').fill('1995-05-10');
  await onboarding.getByText('Uomo', { exact: true }).click();
  await onboarding.getByText('Sedentaria', { exact: true }).click();
  await onboarding.getByText('Perdere peso', { exact: true }).click();
  await onboarding.getByText('Intermedio', { exact: true }).click();
  await onboarding.locator('.choices.days').getByText('3', { exact: true }).click();
  await onboarding.getByRole('button', { name: /Salva profilo/ }).click();

  // Il peso dell'onboarding diventa la prima misurazione (peso unico).
  await expect(page.getByRole('heading', { name: 'Tutto pronto.' })).toBeVisible();

  // Obiettivi giornalieri calcolati dal profilo (uomo, 80 kg, sedentario, 3 allenamenti, dimagrimento).
  const targets = page.getByRole('region', { name: 'Obiettivi giornalieri' });
  await expect(targets).toContainText('kcal al giorno');
  await expect(targets).toContainText('160 g'); // proteine: 2 g/kg
  await expect(targets).toContainText('deficit di');
  await expectNoHorizontalOverflow(page);

  const weightTile = page.locator('.tile').filter({ hasText: 'Peso attuale' });
  await expect(weightTile).toContainText('80');
  await expect(page.getByRole('table')).toContainText('80');

  // Nuova misurazione: aggiorna riquadro, grafico, storico e peso del profilo.
  const form = page.getByRole('region', { name: 'Nuova misurazione' });
  await form.getByLabel('Peso (kg)').fill('78.6');
  await form.getByLabel('Vita (cm)').fill('88');
  await form.getByRole('button', { name: /Aggiungi/ }).click();
  await expect(form.getByRole('status')).toHaveText('Misurazione salvata.');

  await expect(weightTile).toContainText('78,6');
  await expect(weightTile).toContainText('−1,4 kg');
  // Il peso nuovo aggiorna anche gli obiettivi: 2 g/kg di 78,6 kg = 157 g.
  await expect(targets).toContainText('157 g');
  await expect(page.locator('.tile').filter({ hasText: 'Vita' })).toContainText('88');
  await expect(page.getByRole('img', { name: /Andamento del peso: da 80 a 78,6 kg/ })).toBeVisible();
  await expect(page.locator('.stats').filter({ hasText: 'Peso' })).toContainText('78,6 kg');

  // Eliminazione in due passaggi: il peso torna a quello precedente.
  const rows = page.getByRole('table').locator('tbody tr');
  await expect(rows).toHaveCount(2);
  await rows.first().getByRole('button', { name: /Elimina/ }).click();
  await rows.first().getByRole('button', { name: /Conferma eliminazione/ }).click();
  await expect(rows).toHaveCount(1);
  await expect(weightTile).toContainText('80');
  await expect(page.locator('.stats').filter({ hasText: 'Peso' })).toContainText('80 kg');

  // La sessione resta dopo il ricaricamento, poi si esce.
  await page.reload();
  await expect(page.getByRole('heading', { name: 'I tuoi progressi' })).toBeVisible();
  await page.getByRole('button', { name: 'Esci' }).click();
  await expect(page.getByRole('heading', { name: 'Accedi al tuo account' })).toBeVisible();
});

test('credenziali sbagliate mostrano un errore e non fanno entrare', async ({ page }) => {
  await page.goto('/');
  await page.getByLabel('Indirizzo email').fill('nessuno@example.test');
  await page.getByLabel('Password', { exact: true }).fill('password-sbagliata');
  await page.getByRole('button', { name: /^Accedi/ }).click();

  await expect(page.getByRole('alert')).toHaveText('Email o password non corretti.');
  await expect(page.getByRole('heading', { name: 'I tuoi progressi' })).toHaveCount(0);
});

test('nessuno scorrimento orizzontale della pagina, anche con un\'email lunga', async ({ page }) => {
  const { password } = newUser();
  // Email volutamente lunga: in passato allargava la colonna laterale su schermi stretti.
  const email = `utente-con-un-indirizzo-molto-lungo-${Date.now()}@dominio-di-prova-esteso.example.test`;
  await page.goto('/');
  await register(page, email, password);
  await login(page, password);
  await expect(page.getByRole('heading', { name: 'I tuoi progressi' })).toBeVisible();

  // Attende anche il pannello profilo (onboarding), che contiene la riga con l'email.
  await expect(page.locator('.session-bar')).toBeVisible();
  await expectNoHorizontalOverflow(page);
});

async function expectNoHorizontalOverflow(page: Page) {
  const overflow = await page.evaluate(() => {
    const width = document.documentElement.clientWidth;
    const wide = [...document.querySelectorAll('body *')]
      .filter(el => el.getBoundingClientRect().right > width + 1)
      .slice(0, 5)
      .map(el => `${el.tagName.toLowerCase()}.${el.className}`);
    return { extra: document.documentElement.scrollWidth - width, wide };
  });
  expect(overflow.extra, `elementi oltre il bordo: ${overflow.wide.join(', ')}`).toBeLessThanOrEqual(0);
}
