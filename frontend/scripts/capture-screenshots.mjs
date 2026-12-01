#!/usr/bin/env node
/**
 * Screenshot e GIF per il README, dall'account demo (prima: node ../scripts/seed-demo.mjs).
 *
 *   cd frontend && npm run build && npx vite preview --port 4173 &
 *   node scripts/capture-screenshots.mjs
 *
 * Variabili: APP_URL (default http://localhost:4173), DEMO_EMAIL, DEMO_PASSWORD (come seed-demo.mjs).
 * Salva in docs/screenshots/. Nessuna chiamata AI: la chat compare vuota, con le domande suggerite.
 */
import { mkdirSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { chromium } from '@playwright/test';
import sharp from 'sharp';

const APP = process.env.APP_URL ?? 'http://localhost:4173';
const EMAIL = process.env.DEMO_EMAIL ?? 'demo@formaai.test';
const PASSWORD = process.env.DEMO_PASSWORD ?? 'Demo-FormaAI-2026';
const OUT = join(dirname(fileURLToPath(import.meta.url)), '..', '..', 'docs', 'screenshots');
mkdirSync(OUT, { recursive: true });

const browser = await chromium.launch({ channel: process.env.CI ? undefined : 'chrome' });
const frames = [];

async function save(page, name, { full = false } = {}) {
  const png = await page.screenshot({ fullPage: full });
  // PNG a palette: molto più leggeri, nessuna differenza visibile sulle interfacce.
  await sharp(png).png({ palette: true, quality: 90, compressionLevel: 9 }).toFile(join(OUT, `${name}.png`));
  console.log(`• ${name}.png`);
  return png;
}

async function frame(page, delayMs) {
  frames.push({ png: await page.screenshot(), delay: delayMs });
}

async function login(page) {
  await page.goto(APP);
  await page.getByLabel('Indirizzo email').fill(EMAIL);
  await page.getByLabel('Password', { exact: true }).fill(PASSWORD);
  await page.getByRole('button', { name: /^Accedi/ }).click();
  await page.getByRole('navigation', { name: 'Sezioni' }).waitFor();
  await page.evaluate(() => document.fonts.ready);
}

const nav = (page, name) => page.getByRole('navigation', { name: 'Sezioni' }).getByRole('button', { name }).click();
const settle = page => page.waitForLoadState('networkidle').then(() => page.waitForTimeout(500));

// ---------------------------------------------------------------- telefono
{
  const ctx = await browser.newContext({
    viewport: { width: 390, height: 844 }, deviceScaleFactor: 2, isMobile: true, hasTouch: true,
    locale: 'it-IT', timezoneId: 'Europe/Rome', colorScheme: 'dark',
  });
  const page = await ctx.newPage();
  await login(page);

  // Oggi: gli anelli si riempiono (fotogrammi per la GIF), poi lo screenshot fermo.
  await page.getByRole('region', { name: 'Oggi in breve' }).waitFor();
  for (let i = 0; i < 8; i++) {
    await frame(page, 90);
    await page.waitForTimeout(90);
  }
  await page.waitForTimeout(900);
  await save(page, 'phone-home');
  frames.push({ png: await page.screenshot(), delay: 1800 });

  const checkin = page.getByRole('region', { name: /Check-in della settimana/ });
  await checkin.evaluate(el => window.scrollTo(0, el.getBoundingClientRect().top + window.scrollY - 12));
  await page.waitForTimeout(300);
  await save(page, 'phone-checkin');
  await frame(page, 1800);
  await page.evaluate(() => window.scrollTo(0, 0));

  await nav(page, 'Alimentazione');
  await settle(page);
  await save(page, 'phone-diary');
  await frame(page, 1800);

  await page.getByRole('tab', { name: 'Menu settimanale' }).click();
  await settle(page);
  await save(page, 'phone-menu');
  await frame(page, 1600);
  await page.getByRole('button', { name: 'Lista della spesa' }).click();
  const shopping = page.getByRole('dialog', { name: 'Lista della spesa' });
  await shopping.getByRole('heading', { name: 'Lista della spesa' }).waitFor();
  await page.waitForTimeout(600);
  await shopping.scrollIntoViewIfNeeded();
  await page.evaluate(() => {
    const el = document.querySelector('.shopping');
    if (el) window.scrollTo(0, el.getBoundingClientRect().top + window.scrollY - 16);
  });
  await page.waitForTimeout(300);
  await save(page, 'phone-shopping');
  await frame(page, 1800);
  await page.getByRole('button', { name: 'Chiudi la lista della spesa' }).click();

  await nav(page, 'Progressi');
  await settle(page);
  await save(page, 'phone-progress');
  await frame(page, 1800);

  await nav(page, 'Allenamenti');
  await settle(page);
  await save(page, 'phone-training');
  await frame(page, 1600);
  // Modalità allenamento: si apre e si fotografa, senza salvare nulla.
  await page.getByRole('button', { name: 'Inizia' }).first().click();
  await page.waitForTimeout(800);
  await save(page, 'phone-workout');
  await frame(page, 2000);
  await page.evaluate(() => {
    for (const k of Object.keys(localStorage)) if (k.includes('live')) localStorage.removeItem(k);
  });

  await page.getByRole('button', { name: 'Chiedi al coach' }).click();
  await page.waitForTimeout(500);
  await save(page, 'phone-chat');

  await ctx.close();
}

// ---------------------------------------------------------------- desktop
{
  const ctx = await browser.newContext({
    viewport: { width: 1440, height: 900 }, deviceScaleFactor: 1, locale: 'it-IT', timezoneId: 'Europe/Rome', colorScheme: 'dark',
  });
  const page = await ctx.newPage();
  await login(page);
  await page.waitForTimeout(1600);
  await save(page, 'desktop-home');
  await nav(page, 'Progressi');
  await settle(page);
  await save(page, 'desktop-progress');
  await ctx.close();
}

await browser.close();

// ---------------------------------------------------------------- GIF
const width = 300;
const resized = await Promise.all(frames.map(f => sharp(f.png).resize({ width }).png().toBuffer()));
await sharp(resized, { join: { animated: true } })
  .gif({ delay: frames.map(f => f.delay), loop: 0, effort: 8, colours: 128, dither: 0.6 })
  .toFile(join(OUT, 'demo.gif'));
console.log(`• demo.gif (${frames.length} fotogrammi)`);
