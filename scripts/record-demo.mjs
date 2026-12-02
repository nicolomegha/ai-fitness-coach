#!/usr/bin/env node
/**
 * Registra le risposte del backend per la demo statica (frontend/src/demo/fixtures.json).
 *
 *   node scripts/seed-demo.mjs && node scripts/record-demo.mjs
 *
 * Entra con l'account demo e salva le letture che l'interfaccia fa (Oggi, diario giorno per giorno, progressi,
 * piani, check-in, catalogo...), più l'elenco degli alimenti di base per la ricerca nel browser. La demo
 * "vive" nel momento della registrazione (capturedAt): l'orologio della build demo parte da lì.
 * Nessuna chiamata AI.
 */
import { readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const API = process.env.API_URL ?? 'http://localhost:8080/api/v1';
const EMAIL = process.env.DEMO_EMAIL ?? 'demo@formaai.test';
const PASSWORD = process.env.DEMO_PASSWORD ?? 'Demo-FormaAI-2026';
const ROOT = join(dirname(fileURLToPath(import.meta.url)), '..');
const OUT = join(ROOT, 'frontend', 'src', 'demo', 'fixtures.json');

let token;
async function req(method, path, body) {
  const res = await fetch(API + path, {
    method,
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const text = await res.text();
  return { status: res.status, data: text ? JSON.parse(text) : null };
}
async function get(path) {
  const { status, data } = await req('GET', path);
  if (status >= 400) throw new Error(`GET ${path} → ${status}`);
  return status === 204 ? null : data;
}

const login = await req('POST', '/auth/login', { email: EMAIL, password: PASSWORD });
if (login.status !== 200) throw new Error('login demo non riuscito: esegui prima scripts/seed-demo.mjs');
token = login.data.accessToken;

const capturedAt = new Date().toISOString();
const overview = await get('/overview');
const today = overview.today;
const addDays = (iso, n) => {
  const d = new Date(`${iso}T12:00:00Z`);
  d.setUTCDate(d.getUTCDate() + n);
  return d.toISOString().slice(0, 10);
};

const f = {
  capturedAt,
  today,
  me: await get('/users/me'),
  overview,
  profile: await get('/fitness/profile'),
  targets: await get('/fitness/targets'),
  consents: await get('/users/me/consents'),
  notifications: await get('/notifications'),
  checkinLatest: await get('/checkins/latest'),
  checkins: await get('/checkins'),
  adviceLatest: await get('/coach/advice/latest'),
  mealPlan: await get('/nutrition/plan'),
  trainingPlan: await get('/training/plan'),
  trainingPreferences: await get('/training/preferences'),
  exercises: await get('/training/exercises'),
  exercisesUsed: await get('/training/exercises/used'),
  recentFoods: await get('/nutrition/foods/recent'),
  measurements: await get('/measurements?limit=365'),
  workouts: await get(`/training/workouts?from=${addDays(today, -120)}&to=${today}`),
  summary: {},
  trend: {},
  history: {},
  days: {},
  progress: {},
  sessions: {},
  shopping: {},
  alternatives: {},
  products: {},
};

for (const weeks of [4, 8, 12]) f.summary[weeks] = await get(`/training/summary?weeks=${weeks}`);
for (const days of [7, 30, 90, 365]) f.trend[days] = await get(`/measurements/trend?days=${days}`);
for (const days of [7, 14, 30]) f.history[days] = await get(`/nutrition/history?days=${days}`);
for (let i = 0; i < 35; i++) {
  const date = addDays(today, -i);
  const day = await get(`/nutrition/day?date=${date}`);
  if (day.entries.length > 0 || i === 0) f.days[date] = day;
}
for (const ex of f.exercisesUsed) {
  const { status, data } = await req('GET', `/training/progress?exercise=${encodeURIComponent(ex.exerciseKey ?? ex.key)}`);
  if (status === 200) f.progress[ex.exerciseKey ?? ex.key] = data;
}
for (const s of f.trainingPlan.plan?.content.sessions ?? []) {
  f.sessions[s.day] = await get(`/training/plan/sessions/${s.day}`);
}
for (let d = 1; d <= 7; d++) f.shopping[d] = await get(`/nutrition/plan/shopping-list?days=${d}`);
for (const day of f.mealPlan.plan?.content.days ?? []) {
  for (const [mi, meal] of day.meals.entries()) {
    for (const [ii] of meal.items.entries()) {
      const { status, data } = await req('GET', `/nutrition/plan/alternatives?day=${day.day}&meal=${mi}&item=${ii}`);
      if (status === 200 && data.length) f.alternatives[`${day.day}-${mi}-${ii}`] = data;
    }
  }
}
// Un prodotto vero da provare con il codice a barre (se Open Food Facts risponde).
for (const code of ['8076809513753', '8000500310427']) {
  const { status, data } = await req('GET', `/nutrition/foods/products/${code}`);
  if (status === 200) f.products[code] = data;
}

// Alimenti di base per la ricerca nel browser: stesso file del backend.
const csv = readFileSync(join(ROOT, 'backend', 'src', 'main', 'resources', 'nutrition', 'base-foods.csv'), 'utf8');
f.baseFoods = csv.split(/\r?\n/).filter(l => l && !l.startsWith('#')).map(line => {
  const [name, kcal, p, c, fat, fiber, portion, tags] = line.split(';');
  return {
    name, kcal: Number(kcal), proteinG: Number(p), carbsG: Number(c), fatG: Number(fat),
    fiberG: fiber === '' ? null : Number(fiber), servingGrams: portion ? Number(portion) : null, tags: tags ?? '',
  };
});

writeFileSync(OUT, JSON.stringify(f));
const kb = Math.round(JSON.stringify(f).length / 1024);
console.log(`• fixtures.json: ${kb} KB, oggi ${today}, ${Object.keys(f.days).length} giorni di diario, ` +
  `${Object.keys(f.alternatives).length} alternative, ${Object.keys(f.progress).length} esercizi, ` +
  `${Object.keys(f.products).length} prodotti, ${f.baseFoods.length} alimenti di base`);
