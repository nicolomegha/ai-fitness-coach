import * as fs from 'node:fs';
import { expect, test, type Page } from '@playwright/test';

// Font web bloccati e un font largo forzato (Verdana su Windows, DejaVu Sans su Linux): i controlli
// sul layout (scorrimento orizzontale) valgono anche nel caso peggiore e danno lo stesso esito ovunque.
test.beforeEach(async ({ page }) => {
  await page.route(/fonts\.(googleapis|gstatic)\.com/, route => route.abort());
  await page.addInitScript(() => {
    document.addEventListener('DOMContentLoaded', () => {
      const style = document.createElement('style');
      style.textContent = '*{font-family:Verdana,"DejaVu Sans",sans-serif !important}';
      document.head.appendChild(style);
    });
  });
});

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
  // Consenso obbligatorio ai dati sulla salute; funzioni AI lasciate spente.
  await page.getByRole('checkbox', { name: /dati relativi alla salute/ }).check();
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

  // Primo accesso: si parte da "Oggi", con l'invito a compilare il profilo.
  await expect(page.getByRole('navigation', { name: 'Sezioni' }).getByRole('button', { name: 'Oggi' }))
    .toHaveAttribute('aria-current', 'page');
  await expect(page.getByRole('heading', { name: 'Raccontaci di te' })).toBeVisible();
  // Il profilo non è più in ogni pagina: si compila nella sua sezione.
  await expect(page.locator('form.profile-form')).toHaveCount(0);
  await page.getByRole('button', { name: /Compila il profilo/ }).click();
  await expect(page.getByRole('heading', { name: 'Il tuo profilo', exact: true })).toBeVisible();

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
  await expect(page.getByRole('heading', { name: 'I tuoi dati' })).toBeVisible();
  // La pagina profilo mostra i dati salvati e gli obiettivi che ne derivano.
  await expect(page.locator('.stats').filter({ hasText: 'Peso' })).toContainText('80 kg');
  await expect(page.getByRole('region', { name: 'Obiettivi giornalieri' })).toContainText('1920');
  await expectNoHorizontalOverflow(page);

  // "Oggi" si aggiorna: obiettivo calorico (1.920 kcal), peso e invito a creare il piano.
  await page.getByRole('navigation', { name: 'Sezioni' }).getByRole('button', { name: 'Oggi' }).click();
  await expect(page.getByRole('region', { name: 'Calorie di oggi' })).toContainText('/ 1920');
  await expect(page.getByRole('region', { name: 'Peso' })).toContainText('80');
  await expect(page.getByRole('region', { name: 'Allenamento' })).toContainText('Nessun piano');
  await expect(page.getByRole('region', { name: 'La tua settimana' }).getByRole('table')).toBeVisible();
  await expectNoHorizontalOverflow(page);

  await page.getByRole('navigation', { name: 'Sezioni' }).getByRole('button', { name: 'Progressi' }).click();
  await expect(page.getByRole('heading', { name: 'I tuoi progressi' })).toBeVisible();
  await expect(page.getByRole('region', { name: 'Il tuo coach' })).toContainText('pasti e allenamenti');

  // Chat a comparsa dal pulsante in basso a destra (non inviamo messaggi: con una chiave Groq consumerebbe la quota).
  await page.getByRole('button', { name: 'Chiedi al coach' }).click();
  const chat = page.getByRole('dialog', { name: 'Chat con il coach' });
  await expect(chat.getByLabel('Scrivi al coach')).toBeFocused();
  await chat.getByLabel('Scrivi al coach').fill('bozza');
  await expectNoHorizontalOverflow(page);
  await page.keyboard.press('Escape');
  await expect(chat).toBeHidden();
  // La bozza resta riaprendo la chat da un'altra sezione.
  await page.getByRole('navigation', { name: 'Sezioni' }).getByRole('button', { name: 'Allenamenti' }).click();
  await page.getByRole('button', { name: 'Chiedi al coach' }).click();
  await expect(chat.getByLabel('Scrivi al coach')).toHaveValue('bozza');
  await chat.getByRole('button', { name: 'Chiudi la chat' }).click();
  await expect(chat).toBeHidden();
  await page.getByRole('navigation', { name: 'Sezioni' }).getByRole('button', { name: 'Progressi' }).click();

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

  // Eliminazione in due passaggi: il peso torna a quello precedente.
  const rows = page.getByRole('table').locator('tbody tr');
  await expect(rows).toHaveCount(2);
  await rows.first().getByRole('button', { name: /Elimina/ }).click();
  await rows.first().getByRole('button', { name: /Conferma eliminazione/ }).click();
  await expect(rows).toHaveCount(1);
  await expect(weightTile).toContainText('80');

  // La sessione resta dopo il ricaricamento.
  await page.reload();
  await expect(page.getByRole('heading', { name: 'I tuoi progressi' })).toBeVisible();

  // Menu utente in alto a destra: profilo (il peso segue le misurazioni) e uscita.
  await page.getByRole('button', { name: 'Account', exact: true }).click();
  await expect(page.getByRole('menu')).toContainText(email);
  await page.getByRole('menuitem', { name: 'Il tuo profilo' }).click();
  await expect(page.locator('.stats').filter({ hasText: 'Peso' })).toContainText('80 kg');

  // Modifica dal profilo: i dati salvati riempiono il modulo.
  await page.getByRole('button', { name: 'Modifica profilo' }).click();
  await expect(page.locator('form.profile-form').getByLabel('Altezza (cm)')).toHaveValue('180');
  await page.locator('form.profile-form').getByLabel('Altezza (cm)').fill('181');
  await page.getByRole('button', { name: /Salva modifiche/ }).click();
  await expect(page.locator('.stats').filter({ hasText: 'Altezza' })).toContainText('181 cm');

  await page.getByRole('button', { name: 'Account', exact: true }).click();
  await page.getByRole('menuitem', { name: 'Esci' }).click();
  await expect(page.getByRole('heading', { name: 'Accedi al tuo account' })).toBeVisible();
});

test('credenziali sbagliate mostrano un errore e non fanno entrare', async ({ page }) => {
  await page.goto('/');
  // Email sempre diversa: il limite di 5 tentativi sbagliati per email è salvato nel database e durerebbe tra le esecuzioni.
  await page.getByLabel('Indirizzo email').fill(newUser().email);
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
  await expect(page.getByRole('region', { name: 'La tua settimana' })).toBeVisible();

  await expectNoHorizontalOverflow(page);

  // L'email compare nel menu utente e nella pagina profilo: non deve allargare nulla.
  await page.getByRole('button', { name: 'Account', exact: true }).click();
  await expect(page.getByRole('menu')).toContainText(email);
  await expectNoHorizontalOverflow(page);
  await page.getByRole('menuitem', { name: 'Il tuo profilo' }).click();
  await expect(page.getByRole('region', { name: 'Account' })).toContainText(email);
  await expectNoHorizontalOverflow(page);
});

test('privacy: revoca e nuovo consenso, download dei dati, eliminazione dell\'account', async ({ page }) => {
  const { email, password } = newUser();
  await page.goto('/');
  await register(page, email, password);
  await login(page, password);

  await page.getByRole('button', { name: 'Account', exact: true }).click();
  await page.getByRole('menuitem', { name: 'Il tuo profilo' }).click();
  const privacy = page.getByRole('region', { name: 'Privacy e dati' });
  await expect(privacy.getByRole('switch', { name: /Funzioni AI/ })).not.toBeChecked();

  // Download: un file JSON con i dati dell'account.
  const downloadPromise = page.waitForEvent('download');
  await privacy.getByRole('button', { name: /Scarica i miei dati/ }).click();
  const download = await downloadPromise;
  expect(download.suggestedFilename()).toMatch(/^formaai-dati-\d{4}-\d{2}-\d{2}\.json$/);
  const data = JSON.parse(fs.readFileSync((await download.path())!, 'utf8'));
  expect(data.account.email).toBe(email);

  // Revoca: l'app chiede di nuovo il consenso prima di mostrare i dati.
  await privacy.getByRole('button', { name: 'Revoca il consenso ai dati sulla salute' }).click();
  await privacy.getByRole('group', { name: 'Revoca del consenso' }).getByRole('button', { name: 'Revoca' }).click();
  await expect(page.getByRole('heading', { name: 'Prima di continuare' })).toBeVisible();
  await expect(page.getByRole('navigation', { name: 'Sezioni' })).toHaveCount(0);
  await page.getByRole('checkbox', { name: /dati relativi alla salute/ }).check();
  await page.getByRole('button', { name: 'Continua' }).click();
  await expect(page.getByRole('region', { name: 'Privacy e dati' })).toBeVisible();

  // Eliminazione: password sbagliata rifiutata, poi l'account sparisce davvero.
  await privacy.getByRole('button', { name: /Elimina account/ }).click();
  const form = privacy.getByRole('form', { name: "Eliminazione dell'account" });
  await form.getByLabel('Conferma con la password').fill('password-sbagliata');
  await form.getByRole('button', { name: 'Elimina definitivamente' }).click();
  await expect(privacy.getByRole('alert')).toHaveText('Password non corretta.');
  await form.getByLabel('Conferma con la password').fill(password);
  await form.getByRole('button', { name: 'Elimina definitivamente' }).click();
  await expect(page.getByRole('status')).toHaveText('Account e dati eliminati.');

  await page.getByLabel('Indirizzo email').fill(email);
  await login(page, password);
  await expect(page.getByRole('alert')).toHaveText('Email o password non corretti.');
});

test('allenamenti: sceglie tipi combinati, attrezzatura e durata e riceve il piano', async ({ page }) => {
  const { email, password } = newUser();
  await page.goto('/');
  await register(page, email, password);
  await login(page, password);

  await page.getByRole('button', { name: /Compila il profilo/ }).click();
  const onboarding = page.locator('form.profile-form');
  await onboarding.getByLabel('Altezza (cm)').fill('175');
  await onboarding.getByLabel('Peso (kg)').fill('70');
  await onboarding.getByLabel('Data di nascita').fill('1992-04-04');
  await onboarding.getByText('Uomo', { exact: true }).click();
  await onboarding.getByText('Leggera', { exact: true }).click();
  await onboarding.getByText('Mantenermi', { exact: true }).click();
  await onboarding.getByText('Principiante', { exact: true }).click();
  await onboarding.locator('.choices.days').getByText('3', { exact: true }).click();
  await onboarding.getByRole('button', { name: /Salva profilo/ }).click();
  await expect(page.getByRole('heading', { name: 'I tuoi dati' })).toBeVisible();

  await page.getByRole('navigation', { name: 'Sezioni' }).getByRole('button', { name: 'Allenamenti' }).click();
  // Senza consenso alle funzioni AI il piano è a regole: nessuna chiamata a Groq.
  const prefs = page.getByRole('form', { name: 'Scelte di allenamento' });
  await prefs.getByRole('checkbox', { name: /Palestra con pesi/ }).uncheck();
  await prefs.getByRole('checkbox', { name: /Corpo libero/ }).check();
  await prefs.getByRole('checkbox', { name: /Yoga/ }).check();
  await prefs.getByRole('button', { name: 'Un giorno in meno di Yoga' }).click();
  // Attrezzatura e durata sono pulsanti: si clicca il testo (la casella vera è nascosta).
  await prefs.getByText('Palestra attrezzata', { exact: true }).click();
  await prefs.getByText('Elastici', { exact: true }).click();
  await prefs.getByText('30 min', { exact: true }).click();
  await expect(prefs.getByRole('checkbox', { name: 'Palestra attrezzata' })).not.toBeChecked();
  await expect(prefs.getByRole('radio', { name: '30 min' })).toBeChecked();
  await expect(prefs.getByText(/Totale:/)).toHaveText('Totale: 3 giorni a settimana');
  await expectNoHorizontalOverflow(page);
  await prefs.getByRole('button', { name: 'Salva e crea il piano' }).click();

  const plan = page.getByRole('region', { name: 'Il tuo piano' });
  await expect(plan.getByText('In forma con corpo libero e yoga')).toBeVisible();
  await expect(plan.getByText('Corpo libero · 30 min')).toHaveCount(2);
  await expect(plan.getByText('Yoga · 30 min')).toHaveCount(1);
  await expect(page.getByRole('group', { name: 'Le tue scelte di allenamento' })).toContainText('Corpo libero ×2');
  // Con gli elastici, niente sbarra: il rematore si fa con l'elastico.
  await plan.getByText(/1\. Corpo libero A/).click();
  await expect(plan).toContainText('Rematore con elastico');
  // I giorni del profilo seguono le scelte.
  await expect(page.getByRole('region', { name: 'Questa settimana' })).toContainText('/ 3');
});

test('diario alimentare: aggiunge un alimento di base, confronta con gli obiettivi ed elimina', async ({ page }) => {
  const { email, password } = newUser();
  await page.goto('/');
  await register(page, email, password);
  await login(page, password);

  // Profilo completo: servono gli obiettivi per il confronto.
  await page.getByRole('button', { name: /Compila il profilo/ }).click();
  const onboarding = page.locator('form.profile-form');
  await onboarding.getByLabel('Altezza (cm)').fill('170');
  await onboarding.getByLabel('Peso (kg)').fill('65');
  await onboarding.getByLabel('Data di nascita').fill('1990-01-01');
  await onboarding.getByText('Donna', { exact: true }).click();
  await onboarding.getByText('Leggera', { exact: true }).click();
  await onboarding.getByText('Mantenermi', { exact: true }).click();
  await onboarding.getByText('Principiante', { exact: true }).click();
  await onboarding.locator('.choices.days').getByText('2', { exact: true }).click();
  // Preferenze per il menu consigliato.
  await onboarding.getByText('Vegetariana', { exact: true }).click();
  await onboarding.getByText('Glutine', { exact: true }).click();
  await onboarding.getByText('3 pasti', { exact: true }).click();
  await onboarding.getByRole('button', { name: /Salva profilo/ }).click();
  await expect(page.getByRole('heading', { name: 'I tuoi dati' })).toBeVisible();
  await expect(page.locator('.stats').filter({ hasText: 'Alimentazione' })).toContainText('Vegetariana · senza glutine · 3 pasti al giorno');

  await page.getByRole('navigation', { name: 'Sezioni' }).getByRole('button', { name: 'Alimentazione' }).click();
  await expect(page.getByRole('heading', { name: 'Alimentazione' })).toBeVisible();
  await expect(page.locator('.day-progress')).toContainText('obiettivo');

  // Scheda del menu settimanale (non lo generiamo: con una chiave Groq consumerebbe la quota).
  await page.getByRole('tab', { name: /Menu settimanale/ }).click();
  await expect(page.getByRole('region', { name: 'Menu settimanale' })).toContainText('Un menu di 7 giorni');
  await expect(page.getByRole('button', { name: /Crea il mio menu/ })).toBeVisible();
  await expectNoHorizontalOverflow(page);
  await page.getByRole('tab', { name: /Diario/ }).click();

  // Ricerca negli alimenti di base (nessun servizio esterno necessario) e porzione proposta.
  const lunch = page.getByRole('region', { name: 'Pranzo' });
  await lunch.getByRole('button', { name: 'Aggiungi a pranzo' }).click();
  await lunch.getByLabel('Cerca un alimento').fill('petto di pollo');
  // Solo fra gli alimenti di base: i prodotti di Open Food Facts (se raggiungibile) hanno nomi simili.
  const base = lunch.locator('section').filter({ has: page.getByRole('heading', { name: /Alimenti di base/ }) });
  await base.getByRole('button', { name: /^Petto di pollo/ }).click();
  await expect(lunch.getByLabel('Quantità (g)')).toHaveValue('150');
  await lunch.getByLabel('Quantità (g)').fill('200');
  await lunch.getByRole('button', { name: 'Aggiungi a Pranzo' }).click();

  // 200 g di petto di pollo = 220 kcal e 46 g di proteine.
  await expect(lunch.locator('.entry')).toContainText('Petto di pollo');
  await expect(lunch.locator('.entry-kcal')).toHaveText('220 kcal');
  await expect(page.locator('.day-progress .targets-kcal')).toHaveText('220');
  await expect(page.locator('.macro-progress')).toContainText('46');
  await expect(page.getByRole('region', { name: 'Ultimi 7 giorni' })).toContainText('220');
  await expectNoHorizontalOverflow(page);

  // Lo stesso pasto compare in "Oggi": calorie del giorno, grafico e tabella della settimana.
  const nav = page.getByRole('navigation', { name: 'Sezioni' });
  await nav.getByRole('button', { name: 'Oggi' }).click();
  await expect(page.getByRole('region', { name: 'Calorie di oggi' })).toContainText('220');
  const week = page.getByRole('region', { name: 'La tua settimana' });
  await expect(week.getByRole('img', { name: /1 giorno registrato, da 220 a 220 kcal/ })).toBeVisible();
  await expect(week.getByRole('row', { name: /kcal/ })).toContainText('220');
  await expectNoHorizontalOverflow(page);
  await page.getByRole('button', { name: /Apri il diario/ }).click();

  // Eliminazione in due passaggi.
  await lunch.getByRole('button', { name: 'Elimina Petto di pollo' }).click();
  await lunch.getByRole('button', { name: 'Conferma: elimina Petto di pollo' }).click();
  await expect(lunch.locator('.entry')).toHaveCount(0);
  await expect(page.locator('.day-progress .targets-kcal')).toHaveText('0');

  // La sezione scelta resta dopo il ricaricamento.
  await page.reload();
  await expect(page.getByRole('heading', { name: 'Alimentazione' })).toBeVisible();
});

test('allenamenti: registra una sessione, la vede nella settimana, nello storico e nei progressi', async ({ page }) => {
  const { email, password } = newUser();
  await page.goto('/');
  await register(page, email, password);
  await login(page, password);

  await page.getByRole('button', { name: /Compila il profilo/ }).click();
  const onboarding = page.locator('form.profile-form');
  await onboarding.getByLabel('Altezza (cm)').fill('178');
  await onboarding.getByLabel('Peso (kg)').fill('75');
  await onboarding.getByLabel('Data di nascita').fill('1992-03-03');
  await onboarding.getByText('Uomo', { exact: true }).click();
  await onboarding.getByText('Attiva', { exact: true }).click();
  await onboarding.getByText('Aumentare massa', { exact: true }).click();
  await onboarding.getByText('Intermedio', { exact: true }).click();
  await onboarding.locator('.choices.days').getByText('4', { exact: true }).click();
  await onboarding.getByRole('button', { name: /Salva profilo/ }).click();
  await expect(page.getByRole('heading', { name: 'I tuoi dati' })).toBeVisible();

  await page.getByRole('navigation', { name: 'Sezioni' }).getByRole('button', { name: 'Allenamenti' }).click();
  const week = page.getByRole('region', { name: 'Questa settimana' });
  await expect(week).toContainText('/ 4');
  await expect(week).toContainText('ne mancano 4');

  // Il piano non viene generato qui: con una chiave Groq consumerebbe la quota.
  await page.getByRole('button', { name: /Registra allenamento/ }).click();
  const form = page.locator('form.workout-form');
  await form.getByLabel('Nome').fill('Gambe');
  await form.getByLabel('Durata (min, facoltativa)').fill('45');
  await form.getByLabel('Aggiungi esercizio').fill('squat con');
  await form.getByRole('button', { name: /Squat con bilanciere/ }).click();
  await form.getByLabel('Ripetizioni serie 1 di Squat con bilanciere').fill('8');
  await form.getByLabel('Kg serie 1 di Squat con bilanciere').fill('60');
  await form.getByRole('button', { name: 'Aggiungi serie' }).click();
  await form.getByLabel('Aggiungi esercizio').fill('Saltelli');
  await form.getByRole('button', { name: /Aggiungi «Saltelli»/ }).click();
  await form.getByLabel('Ripetizioni serie 1 di Saltelli').fill('30');
  await form.getByRole('button', { name: /Salva allenamento/ }).click();

  await expect(page.getByRole('status').filter({ hasText: 'Allenamento salvato.' })).toBeVisible();
  await expect(week).toContainText('ne mancano 3');
  const history = page.getByRole('region', { name: 'Storico' });
  await expect(history).toContainText('Gambe');
  await expect(history).toContainText('3 serie');
  await expect(history).toContainText('960 kg sollevati'); // 2 × 8 × 60
  await history.getByText('Gambe').click();
  await expect(history).toContainText('8 × 60 kg, 8 × 60 kg');
  await expect(page.getByLabel('Esercizio')).toContainText('Squat con bilanciere');
  await expectNoHorizontalOverflow(page);

  await history.getByRole('button', { name: 'Elimina Gambe' }).click();
  await history.getByRole('button', { name: 'Conferma: elimina Gambe' }).click();
  await expect(history).toContainText('Nessun allenamento registrato');
  await expect(week).toContainText('ne mancano 4');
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
