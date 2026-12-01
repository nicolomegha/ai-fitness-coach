#!/usr/bin/env node
/**
 * Account demo con dati realistici, per screenshot, video e presentazioni.
 *
 *   node scripts/seed-demo.mjs
 *
 * Crea (o ricrea da zero) l'utente demo sul backend locale e lo riempie con 8 settimane di pesate e misure,
 * 3 settimane di diario alimentare, un piano di allenamento seguito con carichi in crescita, il menu
 * settimanale e la lista della spesa. Nessuna chiamata AI: l'account non dà il consenso all'AI, quindi piani
 * e consigli sono quelli calcolati dalle regole dell'app.
 *
 * Variabili (facoltative):
 *   API_URL        default http://localhost:8080/api/v1
 *   MAILPIT_URL    default http://localhost:8025 (per confermare l'email in automatico)
 *   DEMO_EMAIL     default demo@formaai.test
 *   DEMO_PASSWORD  default Demo-FormaAI-2026 (solo per l'ambiente locale: non usarla altrove)
 *
 * In locale il backend limita le registrazioni per IP: se lo script risponde 429, avvia il backend con
 * REGISTRATIONS_PER_IP_HOUR=1000 (vedi README).
 */

const API = process.env.API_URL ?? 'http://localhost:8080/api/v1';
const MAILPIT = process.env.MAILPIT_URL ?? 'http://localhost:8025';
const EMAIL = process.env.DEMO_EMAIL ?? 'demo@formaai.test';
const PASSWORD = process.env.DEMO_PASSWORD ?? 'Demo-FormaAI-2026';

// ------------------------------------------------------------------ utilità

let token = null;

async function call(method, path, body, { ok = [200, 201, 204], quiet = false } = {}) {
  const res = await fetch(API + path, {
    method,
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const text = await res.text();
  const data = text ? JSON.parse(text) : null;
  if (!ok.includes(res.status)) {
    if (quiet) return { status: res.status, data };
    throw new Error(`${method} ${path} → ${res.status} ${text.slice(0, 300)}`);
  }
  return { status: res.status, data };
}

/** Numeri ripetibili: ogni esecuzione produce gli stessi dati. */
let seed = 20261201;
function rand() {
  seed = (seed * 1103515245 + 12345) % 2147483648;
  return seed / 2147483648;
}
const jitter = (value, pct) => value * (1 + (rand() * 2 - 1) * pct);
const round1 = n => Math.round(n * 10) / 10;

const today = new Date();
today.setHours(12, 0, 0, 0);
function daysAgo(n) {
  const d = new Date(today);
  d.setDate(d.getDate() - n);
  return d;
}
const iso = d => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
/** Lunedì = 1 … domenica = 7. */
const weekday = d => ((d.getDay() + 6) % 7) + 1;

// ------------------------------------------------------------------ account

async function login() {
  const { status, data } = await call('POST', '/auth/login', { email: EMAIL, password: PASSWORD }, { ok: [200], quiet: true });
  if (status !== 200) return false;
  token = data.accessToken;
  return true;
}

async function verifyEmail() {
  // Il link di conferma arriva su Mailpit: si legge il token e si conferma come farebbe l'utente.
  for (let attempt = 0; attempt < 10; attempt++) {
    const list = await fetch(`${MAILPIT}/api/v1/search?query=${encodeURIComponent(`to:${EMAIL}`)}`).then(r => r.json()).catch(() => null);
    const id = list?.messages?.[0]?.ID;
    if (id) {
      const msg = await fetch(`${MAILPIT}/api/v1/message/${id}`).then(r => r.json());
      const match = /[?&]verify=([A-Za-z0-9_-]+)/.exec(msg.Text ?? '');
      if (match) {
        await call('POST', '/auth/verify-email', { token: match[1] });
        return true;
      }
    }
    await new Promise(r => setTimeout(r, 500));
  }
  return false;
}

async function freshAccount() {
  if (await login()) {
    await call('DELETE', '/users/me', { password: PASSWORD });
    console.log('• account demo precedente eliminato');
    token = null;
  }
  await call('POST', '/auth/register', { email: EMAIL, password: PASSWORD, healthDataConsent: true, aiConsent: false });
  const verified = await verifyEmail();
  if (!(await login())) throw new Error('login demo non riuscito');
  console.log(`• account ${EMAIL} creato${verified ? ' ed email confermata' : ' (email non confermata: Mailpit non raggiungibile)'}`);
}

// ------------------------------------------------------------------ profilo e misure

const START_KG = 86.9;
const NOW_KG = 82.4;
const WEEKS = 8;

async function profileAndMeasurements() {
  await call('PUT', '/fitness/profile', {
    heightCm: 178,
    weightKg: NOW_KG,
    birthDate: `${today.getFullYear() - 31}-04-18`,
    fitnessGoal: 'WEIGHT_LOSS',
    experienceLevel: 'INTERMEDIATE',
    trainingDaysPerWeek: 4,
    sex: 'MALE',
    activityLevel: 'LIGHT',
  });

  // 2-3 pesate a settimana, al mattino, con le normali oscillazioni giornaliere; vita ogni settimana.
  let count = 0;
  for (let day = WEEKS * 7; day >= 1; day--) {
    const d = daysAgo(day);
    const wd = weekday(d);
    if (![1, 4, 6].includes(wd) || (wd === 6 && rand() < 0.4)) continue;
    const progress = 1 - day / (WEEKS * 7);
    const kg = START_KG - (START_KG - NOW_KG) * progress + (rand() - 0.5) * 0.6;
    const at = new Date(d);
    at.setHours(7, 20 + Math.floor(rand() * 30), 0, 0);
    const body = { measuredAt: at.toISOString(), weightKg: round1(kg) };
    if (wd === 1) body.waistCm = round1(95.5 - 5 * progress + (rand() - 0.5) * 0.4);
    await call('POST', '/measurements', body);
    count++;
  }
  console.log(`• profilo e ${count} misurazioni in ${WEEKS} settimane (${START_KG} → ${NOW_KG} kg)`);
}

// ------------------------------------------------------------------ diario alimentare

// [nome, grammi, kcal, proteine, carboidrati, grassi] per la porzione indicata.
const F = {
  yogurt: ['Yogurt greco 0%', 170, 99, 17.3, 6.1, 0.7],
  avena: ['Fiocchi d\'avena', 40, 152, 5.4, 25.2, 2.8],
  mirtilli: ['Mirtilli', 80, 46, 0.6, 11.6, 0.3],
  miele: ['Miele', 10, 30, 0, 8.2, 0],
  pane: ['Pane integrale', 60, 145, 5.6, 25.2, 1.6],
  uova: ['Uova', 110, 157, 13.8, 0.8, 10.9],
  latte: ['Latte parzialmente scremato', 200, 92, 6.6, 9.6, 3.2],
  caffe: ['Caffè espresso', 30, 1, 0.1, 0, 0],
  fette: ['Fette biscottate integrali', 30, 122, 3.9, 21.3, 1.8],
  marmellata: ['Marmellata di albicocche', 20, 44, 0.1, 10.8, 0],
  pasta: ['Pasta integrale (cruda)', 90, 313, 12, 59.4, 2.3],
  pomodoro: ['Passata di pomodoro', 100, 24, 1.3, 4.5, 0.2],
  tonno: ['Tonno al naturale', 120, 123, 28.4, 0, 0.9],
  riso: ['Riso basmati (crudo)', 80, 284, 6.5, 62.2, 0.6],
  pollo: ['Petto di pollo', 180, 198, 41.4, 0, 2.2],
  zucchine: ['Zucchine', 200, 34, 2.6, 6.2, 0.6],
  olio: ['Olio extravergine d\'oliva', 10, 90, 0, 0, 10],
  salmone: ['Salmone al forno', 160, 333, 32.6, 0, 22.3],
  patate: ['Patate al forno', 200, 170, 4, 37.4, 0.2],
  insalata: ['Insalata mista', 100, 18, 1.4, 2.5, 0.3],
  lenticchie: ['Lenticchie (cotte)', 200, 232, 18, 40, 0.8],
  farro: ['Farro (crudo)', 70, 236, 10.2, 47.2, 1.8],
  feta: ['Feta', 40, 106, 5.7, 1.6, 8.5],
  pomodorini: ['Pomodorini', 150, 27, 1.4, 5.3, 0.3],
  manzo: ['Manzo magro alla griglia', 150, 237, 39, 0, 8.6],
  broccoli: ['Broccoli', 200, 68, 5.6, 13.2, 0.8],
  merluzzo: ['Merluzzo al vapore', 180, 148, 32.4, 0, 1.3],
  mela: ['Mela', 180, 94, 0.5, 25, 0.3],
  banana: ['Banana', 120, 107, 1.3, 27.4, 0.4],
  mandorle: ['Mandorle', 25, 145, 5.3, 5.4, 12.5],
  proteine: ['Proteine whey', 30, 117, 24, 2.1, 1.5],
  bresaola: ['Bresaola', 50, 76, 16, 0.2, 1.3],
  grana: ['Parmigiano Reggiano', 20, 79, 6.6, 0, 5.8],
  pizza: ['Pizza margherita', 350, 875, 35, 112, 31.5],
  birra: ['Birra chiara', 330, 142, 1.6, 11.6, 0],
};

const BREAKFASTS = [
  ['yogurt', 'avena', 'mirtilli', 'miele', 'caffe'],
  ['pane', 'uova', 'caffe'],
  ['latte', 'fette', 'marmellata', 'caffe'],
  ['yogurt', 'avena', 'banana', 'caffe'],
];
const LUNCHES = [
  ['pasta', 'pomodoro', 'tonno', 'olio', 'insalata'],
  ['riso', 'pollo', 'zucchine', 'olio'],
  ['farro', 'feta', 'pomodorini', 'olio'],
  ['lenticchie', 'pane', 'insalata', 'olio'],
];
const DINNERS = [
  ['salmone', 'patate', 'insalata'],
  ['pollo', 'broccoli', 'pane', 'olio'],
  ['manzo', 'zucchine', 'patate', 'olio'],
  ['merluzzo', 'broccoli', 'patate', 'olio'],
];
const SNACKS = [['yogurt', 'mela'], ['proteine', 'banana'], ['bresaola', 'grana'], ['yogurt', 'mirtilli']];

function entries(date, meal, keys) {
  return keys.map(k => {
    const [name, grams, kcal, p, c, f] = F[k];
    const scale = k === 'caffe' || k === 'olio' ? 1 : jitter(1, 0.12);
    return {
      eatenOn: date, meal, name, source: 'BASE',
      grams: round1(grams * scale), kcal: round1(kcal * scale),
      proteinG: round1(p * scale), carbsG: round1(c * scale), fatG: round1(f * scale),
    };
  });
}

async function diary() {
  let days = 0;
  let items = 0;
  for (let day = 20; day >= 0; day--) {
    const d = daysAgo(day);
    const date = iso(d);
    const wd = weekday(d);
    // Due giorni dimenticati in tre settimane, come capita davvero.
    if (day === 17 || day === 11) continue;
    const plan = [];
    plan.push(...entries(date, 'BREAKFAST', BREAKFASTS[day % 4]));
    plan.push(...entries(date, 'SNACK', SNACKS[(day + 1) % 4]));
    plan.push(...entries(date, 'LUNCH', LUNCHES[(day + 2) % 4]));
    if (day > 0) {
      // Il sabato sera pizza e birra: il diario realistico non è perfetto.
      plan.push(...entries(date, 'DINNER', wd === 6 ? ['pizza', 'birra'] : DINNERS[(day + 3) % 4]));
      if (wd !== 6 && day % 2 === 0) plan.push(...entries(date, 'SNACK', ['proteine', 'mandorle']));
    }
    for (const e of plan) await call('POST', '/nutrition/entries', e);
    days++;
    items += plan.length;
  }
  console.log(`• diario: ${items} alimenti in ${days} giorni (oggi colazione, spuntino e pranzo)`);
}

// ------------------------------------------------------------------ allenamenti

// Carico di partenza (kg) per gli esercizi del catalogo: i nomi non trovati usano il gruppo muscolare.
const BASE_LOAD = {
  squat: 70, back_squat: 70, front_squat: 50, deadlift: 90, romanian_deadlift: 60, bench_press: 62.5,
  incline_bench_press: 50, overhead_press: 37.5, barbell_row: 55, leg_press: 140, lat_pulldown: 55,
  seated_cable_row: 50, dumbbell_bench_press: 24, dumbbell_row: 26, dumbbell_shoulder_press: 18,
  lateral_raise: 8, biceps_curl: 12, dumbbell_curl: 12, triceps_pushdown: 25, leg_curl: 40, leg_extension: 45,
  hip_thrust: 80, lunge: 16, walking_lunge: 16, calf_raise: 60, goblet_squat: 24, face_pull: 20, chest_fly: 14,
};
const GROUP_LOAD = { legs: 50, glutes: 50, chest: 40, back: 45, shoulders: 15, arms: 12, core: 0 };

function loadFor(ex, catalog) {
  const info = catalog.get(ex.exerciseKey);
  const bodyweight = !info || /NONE|BODYWEIGHT/i.test(info.equipment ?? '') || /CARDIO|MOBILITY|BODYWEIGHT/i.test(info.type ?? '');
  if (bodyweight) return null;
  const base = BASE_LOAD[ex.exerciseKey] ?? GROUP_LOAD[(info.group ?? '').toLowerCase()] ?? 20;
  return base || null;
}

function setsFor(ex, catalog, week) {
  const text = ex.reps ?? '10';
  const out = [];
  const minutes = /(\d+)\s*min/.exec(text);
  const seconds = /(\d+)\s*s\b/.exec(text);
  const range = /(\d+)(?:\s*-\s*(\d+))?/.exec(text);
  const load = loadFor(ex, catalog);
  for (let i = 0; i < Math.max(1, ex.sets); i++) {
    if (minutes) out.push({ exerciseKey: ex.exerciseKey, exerciseName: ex.name, durationSec: Number(minutes[1]) * 60 });
    else if (seconds) out.push({ exerciseKey: ex.exerciseKey, exerciseName: ex.name, durationSec: Number(seconds[1]) + week * 5 });
    else {
      const low = Number(range?.[1] ?? 10);
      const high = Number(range?.[2] ?? low);
      // Doppia progressione: le ripetizioni salgono nella fascia, poi sale il carico.
      const reps = Math.min(high, low + week + (i === 0 ? 1 : 0) - (i === ex.sets - 1 ? 1 : 0));
      const weightKg = load === null ? undefined : Math.round((load + week * 2.5) * 2) / 2;
      out.push({ exerciseKey: ex.exerciseKey, exerciseName: ex.name, reps: Math.max(1, reps), weightKg });
    }
  }
  return out;
}

async function training() {
  const catalogList = (await call('GET', '/training/exercises')).data;
  const catalog = new Map(catalogList.map(e => [e.key, e]));
  const state = (await call('POST', '/training/plan')).data;
  const plan = state.plan;
  const sessions = plan.content.sessions;

  // Lun, mar, gio, sab: le sessioni del piano a rotazione, per 3 settimane più il lunedì di questa.
  const thisMonday = daysAgo(weekday(today) - 1);
  let done = 0;
  for (let w = 3; w >= 0; w--) {
    const days = w === 0 ? [1] : [1, 2, 4, 6];
    for (const [i, wd] of days.entries()) {
      const d = new Date(thisMonday);
      d.setDate(d.getDate() - w * 7 + (wd - 1));
      if (d > today) continue;
      // Una sessione saltata due settimane fa.
      if (w === 2 && wd === 6) continue;
      const session = sessions[i % sessions.length];
      const week = 3 - w;
      const sets = session.exercises.flatMap(ex => setsFor(ex, catalog, week));
      await call('POST', '/training/workouts', {
        performedOn: iso(d),
        title: session.name,
        durationMin: session.minutes ?? 55,
        perceivedEffort: 7 + (week % 2),
        planId: w === 0 ? plan.id : undefined,
        planDay: w === 0 ? session.day : undefined,
        sets,
      });
      done++;
    }
  }
  console.log(`• piano "${plan.content.title}" (${sessions.length} sessioni) e ${done} allenamenti registrati`);
}

// ------------------------------------------------------------------ menu e consiglio

async function mealPlanAndAdvice() {
  const { data } = await call('POST', '/nutrition/plan');
  console.log(`• menu settimanale: ${data.plan?.content?.title ?? 'creato'}`);
  const advice = await call('POST', '/coach/advice', undefined, { ok: [200, 201], quiet: true });
  console.log(advice.status < 300 ? '• consiglio del coach calcolato' : `• consiglio del coach non disponibile (${advice.status})`);
  const checkin = await call('GET', '/checkins/latest', undefined, { ok: [200, 204] });
  console.log(checkin.status === 200 ? '• check-in della settimana scorsa pronto (non letto)' : '• check-in non disponibile');
}

// ------------------------------------------------------------------ via

try {
  await freshAccount();
  await profileAndMeasurements();
  await diary();
  await training();
  await mealPlanAndAdvice();
  console.log(`\nFatto. Accedi con ${EMAIL} (password: variabile DEMO_PASSWORD o il default in questo file).`);
} catch (err) {
  console.error('\nErrore:', err.message);
  process.exit(1);
}
