/**
 * Finto backend della demo statica: risponde alle chiamate dell'app dentro il browser.
 *
 * Le letture vengono dalle risposte vere registrate sull'account demo (fixtures.json, scripts/record-demo.mjs).
 * Le modifiche più comuni funzionano davvero in memoria (pasti, pesate, allenamenti, menu) e aggiornano i
 * riepiloghi; ricaricando la pagina si riparte dai dati iniziali. Le funzioni AI rispondono con testi
 * dimostrativi.
 */
import { AxiosError, AxiosHeaders, type AxiosAdapter, type AxiosResponse, type InternalAxiosRequestConfig } from 'axios';
import fixtures from './fixtures.json';

/* eslint-disable @typescript-eslint/no-explicit-any */
type Json = any;

const f: Json = structuredClone(fixtures);
// Nella demo le funzioni AI (simulate) sono già consentite: nessuna richiesta di consenso.
f.consents.ai = { ...f.consents.ai, granted: true };
const TODAY: string = f.today;
const RECORDED_PLAN_ID: string | undefined = f.trainingPlan.plan?.id;
/** Piano attivo: quello registrato, oppure una scheda caricata durante la visita. */
const planId = (): string | undefined => f.trainingPlan.plan?.id;

// ------------------------------------------------------------------ utilità

const r1 = (n: number) => Math.round(n * 10) / 10;
const uuid = () => (crypto.randomUUID ? crypto.randomUUID() : `demo-${Math.random().toString(36).slice(2)}`);
const nowIso = () => new Date().toISOString();
const norm = (s: string) => s.toLowerCase().normalize('NFD').replace(/[̀-ͯ]/g, '');

function addDays(iso: string, n: number) {
  const d = new Date(`${iso}T12:00:00Z`);
  d.setUTCDate(d.getUTCDate() + n);
  return d.toISOString().slice(0, 10);
}

function totals(items: Json[]) {
  const t = { kcal: 0, proteinG: 0, carbsG: 0, fatG: 0, fiberG: 0 };
  for (const e of items) {
    t.kcal += e.kcal ?? 0;
    t.proteinG += e.proteinG ?? 0;
    t.carbsG += e.carbsG ?? 0;
    t.fatG += e.fatG ?? 0;
    t.fiberG += e.fiberG ?? 0;
  }
  return { kcal: r1(t.kcal), proteinG: r1(t.proteinG), carbsG: r1(t.carbsG), fatG: r1(t.fatG), fiberG: r1(t.fiberG) };
}

class HttpError {
  constructor(public status: number, public body: Json = {}) {}
}
const fail = (status: number, error?: string): never => {
  throw new HttpError(status, error ? { error } : {});
};

/** Token finto con scadenza lontana: l'app lo legge come un JWT vero. */
function fakeToken() {
  const enc = (o: object) => btoa(JSON.stringify(o)).replace(/=+$/, '').replace(/\+/g, '-').replace(/\//g, '_');
  return `${enc({ alg: 'none', typ: 'JWT' })}.${enc({ sub: f.me.id, exp: Math.floor(Date.now() / 1000) + 30 * 86400 })}.demo`;
}
const loginResponse = () => ({ id: f.me.id, email: f.me.email, accessToken: fakeToken(), tokenType: 'Bearer', emailVerified: true });

// ------------------------------------------------------------------ diario

function day(date: string) {
  if (!f.days[date]) {
    f.days[date] = { date, entries: [], totals: totals([]), targets: f.targets };
  }
  return f.days[date];
}

function refreshDay(date: string) {
  const d = day(date);
  d.entries.sort((a: Json, b: Json) => a.createdAt.localeCompare(b.createdAt));
  d.totals = totals(d.entries);
  for (const h of Object.values<Json>(f.history)) {
    const row = h.days.find((x: Json) => x.date === date);
    if (row) {
      row.entries = d.entries.length;
      row.totals = d.totals;
    }
  }
  refreshOverview();
}

function addEntry(input: Json) {
  const entry = {
    brand: null, grams: null, fiberG: null, sourceRef: null, ...input,
    id: uuid(), createdAt: nowIso(),
  };
  day(entry.eatenOn).entries.push(entry);
  // Tra i recenti, in cima.
  if (entry.grams) {
    f.recentFoods = f.recentFoods.filter((x: Json) => x.name !== entry.name);
    const per = (v: number | null) => (v === null || v === undefined ? null : r1((v * 100) / entry.grams));
    f.recentFoods.unshift({
      source: entry.source, ref: entry.sourceRef, name: entry.name, brand: entry.brand, servingGrams: entry.grams,
      per100g: { kcal: per(entry.kcal), proteinG: per(entry.proteinG), carbsG: per(entry.carbsG), fatG: per(entry.fatG), fiberG: per(entry.fiberG) },
      needsDetails: false,
    });
  }
  refreshDay(entry.eatenOn);
  return entry;
}

// ------------------------------------------------------------------ riepiloghi

function weekState() {
  const { weekStart, weekEnd } = f.trainingPlan;
  const inWeek = f.workouts.filter((w: Json) => w.performedOn >= weekStart && w.performedOn <= weekEnd);
  const completed = [...new Set<number>(inWeek.filter((w: Json) => w.planId && w.planId === planId() && w.planDay).map((w: Json) => w.planDay))].sort();
  return { sessionsThisWeek: inWeek.length, completedPlanDays: completed };
}

function refreshOverview() {
  const o = f.overview;
  const today = day(TODAY);
  o.todayNutrition = today.totals;
  o.todayEntries = today.entries.length;

  for (const row of o.days) {
    const d = f.days[row.date];
    const n = d?.entries.length ?? 0;
    row.entries = n;
    row.kcal = n ? d.totals.kcal : null;
    row.proteinG = n ? d.totals.proteinG : null;
    const ws = f.workouts.filter((w: Json) => w.performedOn === row.date);
    row.workouts = ws.length;
    row.minutes = ws.reduce((m: number, w: Json) => m + (w.durationMin ?? 0), 0);
  }

  const weights = f.measurements.filter((m: Json) => m.weightKg !== null)
    .sort((a: Json, b: Json) => b.measuredAt.localeCompare(a.measuredAt));
  if (weights.length) {
    const latest = weights[0];
    const latestDate = latest.measuredAt.slice(0, 10);
    const weekAgo = weights.find((m: Json) => m.measuredAt.slice(0, 10) <= addDays(latestDate, -7));
    o.weight = { latestKg: latest.weightKg, latestDate, change7dKg: weekAgo ? r1(latest.weightKg - weekAgo.weightKg) : null };
  } else {
    o.weight = null;
  }

  const week = weekState();
  Object.assign(f.trainingPlan, week);
  o.week.sessionsThisWeek = week.sessionsThisWeek;
  o.week.completedPlanDays = week.completedPlanDays;
  const sessions = f.trainingPlan.plan?.content.sessions ?? [];
  const next = sessions.find((s: Json) => !week.completedPlanDays.includes(s.day));
  o.week.next = next
    ? { planId: planId(), day: next.day, name: next.name, focus: next.focus, exercises: next.exercises.length }
    : null;
}

function refreshTrends() {
  const weights = f.measurements.filter((m: Json) => m.weightKg !== null)
    .sort((a: Json, b: Json) => b.measuredAt.localeCompare(a.measuredAt));
  const latest = weights[0];
  for (const t of Object.values<Json>(f.trend)) {
    if (!t.weightKg || !latest) continue;
    t.weightKg.latest = latest.weightKg;
    t.weightKg.latestAt = latest.measuredAt;
    t.weightKg.change = r1(latest.weightKg - t.weightKg.start);
  }
}

// ------------------------------------------------------------------ allenamenti

function workoutFrom(input: Json) {
  const exercises: Json[] = [];
  for (const s of input.sets) {
    const last = exercises[exercises.length - 1];
    const set = { reps: s.reps ?? null, weightKg: s.weightKg ?? null, durationSec: s.durationSec ?? null, distanceKm: s.distanceKm ?? null };
    if (last && last.exerciseName === s.exerciseName) last.sets.push(set);
    else exercises.push({ exerciseKey: s.exerciseKey ?? null, exerciseName: s.exerciseName, sets: [set] });
  }
  const volumeKg = input.sets.reduce((v: number, s: Json) => v + (s.reps ?? 0) * (s.weightKg ?? 0), 0);
  return {
    id: uuid(), performedOn: input.performedOn, title: input.title, durationMin: input.durationMin ?? null,
    perceivedEffort: input.perceivedEffort ?? null, notes: input.notes ?? null, planId: input.planId ?? null,
    planDay: input.planDay ?? null, createdAt: nowIso(), exercises, totalSets: input.sets.length, volumeKg: r1(volumeKg),
  };
}

function bumpSummary(w: Json, sign: 1 | -1) {
  for (const s of Object.values<Json>(f.summary)) {
    const week = s.weeks.find((x: Json) => w.performedOn >= x.weekStart && w.performedOn <= addDays(x.weekStart, 6));
    if (!week) continue;
    week.sessions += sign;
    week.minutes += sign * (w.durationMin ?? 0);
    week.volumeKg = r1(week.volumeKg + sign * w.volumeKg);
  }
}

// ------------------------------------------------------------------ menu

function mealPlanState() {
  return { ...f.mealPlan, today: f.mealPlan.today };
}

function replaceInPlan(from: string, to: string, dayNumber: number, meal: string | null) {
  const plan = f.mealPlan.plan;
  if (!plan) fail(404, 'PLAN_NOT_FOUND');
  let changed = 0;
  for (const d of plan.content.days) {
    if (d.day !== dayNumber) continue;
    d.meals.forEach((m: Json, mi: number) => {
      if (meal && m.meal !== meal) return;
      m.items = m.items.map((item: Json, ii: number) => {
        if (item.name !== from) return item;
        const alt = (f.alternatives[`${d.day}-${mi}-${ii}`] ?? []).find((a: Json) => a.name === to)
          ?? Object.values<Json[]>(f.alternatives).flat().find(a => a.name === to);
        if (!alt) return item;
        changed++;
        return { fiberG: 0, ...alt };
      });
      m.totals = totals(m.items);
    });
    d.totals = totals(d.meals.flatMap((m: Json) => m.items));
  }
  if (!changed) fail(400, 'SWAP_NOT_POSSIBLE');
}

function shoppingList(days: number[]) {
  const order: string[] = [];
  const items = new Map<string, { category: string; grams: number; kind: 'g' | 'ml' | 'egg' }>();
  for (const d of days) {
    for (const g of f.shopping[d]?.groups ?? []) {
      if (!order.includes(g.category)) order.push(g.category);
      for (const it of g.items) {
        const kind = /uov/.test(it.quantity) ? 'egg' : /\b(ml|l)$/.test(it.quantity) ? 'ml' : 'g';
        const prev = items.get(it.name);
        items.set(it.name, { category: g.category, kind, grams: (prev?.grams ?? 0) + it.grams });
      }
    }
  }
  const quantity = ({ grams, kind }: { grams: number; kind: string }) => {
    if (kind === 'egg') {
      const n = Math.max(1, Math.ceil(grams / 55));
      return `${n} ${n === 1 ? 'uovo' : 'uova'}`;
    }
    const unit = kind === 'ml' ? ['ml', 'l'] : ['g', 'kg'];
    if (grams >= 1000) return `${(Math.ceil(grams / 100) / 10).toLocaleString('it-IT')} ${unit[1]}`;
    return `${Math.ceil(grams / 10) * 10} ${unit[0]}`;
  };
  return {
    planId: f.mealPlan.plan?.id,
    days,
    groups: order.map(category => ({
      category,
      items: [...items.entries()].filter(([, v]) => v.category === category)
        .sort(([a], [b]) => a.localeCompare(b, 'it'))
        .map(([name, v]) => ({ name, grams: Math.round(v.grams), quantity: quantity(v) })),
    })).filter(g => g.items.length),
  };
}

// ------------------------------------------------------------------ ricerca alimenti e "AI"

function baseItem(b: Json) {
  return {
    source: 'BASE', ref: null, name: b.name, brand: null, servingGrams: b.servingGrams,
    per100g: { kcal: b.kcal, proteinG: b.proteinG, carbsG: b.carbsG, fatG: b.fatG, fiberG: b.fiberG }, needsDetails: false,
  };
}

function search(q: string) {
  const words = norm(q).split(/\s+/).filter(Boolean);
  const match = (name: string) => words.every(w => norm(name).includes(w));
  return {
    base: f.baseFoods.filter((b: Json) => match(b.name)).slice(0, 15).map(baseItem),
    recent: f.recentFoods.filter((x: Json) => match(x.name)).slice(0, 5),
    products: [],
    productsUnavailable: false,
  };
}

function portion(b: Json, grams: number) {
  const k = grams / 100;
  return { name: b.name, grams, kcal: r1(b.kcal * k), proteinG: r1(b.proteinG * k), carbsG: r1(b.carbsG * k), fatG: r1(b.fatG * k), fiberG: b.fiberG === null ? null : r1(b.fiberG * k) };
}

/** Stima dimostrativa: riconosce gli alimenti di base citati nella descrizione, con le porzioni tipiche. */
function estimate(description: string) {
  const text = norm(description);
  const found = f.baseFoods.filter((b: Json) => {
    const first = norm(b.name.replace(/\s*\(.*\)/, '')).split(' ')[0];
    return first.length > 3 && text.includes(first);
  });
  const unique = found.filter((b: Json, i: number) => found.findIndex((x: Json) => norm(x.name).split(' ')[0] === norm(b.name).split(' ')[0]) === i);
  const items = (unique.length ? unique.slice(0, 5) : f.baseFoods.filter((b: Json) => /^Pasta di semola \(cotta\)|^Passata/.test(b.name)))
    .map((b: Json) => portion(b, b.servingGrams ?? 100));
  return { items, remainingToday: 19 };
}

// ------------------------------------------------------------------ scheda della palestra

/** Lettura simulata: qualunque foto o testo diventa la stessa scheda di esempio, da controllare e salvare. */
function importDraft() {
  const ex = (key: string, sets: number, reps: string, restSec: number, notes: string | null = null) => {
    const e = f.exercises.find((x: Json) => x.key === key);
    return { exerciseKey: key, name: e?.name ?? key, sets, reps, restSec, notes };
  };
  return {
    remainingToday: 9,
    draft: {
      title: 'Scheda della palestra (esempio)',
      summary: 'Nella demo la lettura è simulata: qualunque foto o testo diventa questa scheda.',
      tips: [],
      sessions: [
        { day: 1, name: 'Giorno A', focus: 'Petto e tricipiti', type: 'GYM', minutes: null, exercises: [
          ex('bench-press', 4, '8-10', 90), ex('incline-dumbbell-press', 3, '10', 75), ex('chest-fly', 3, '12', 60),
          ex('triceps-pushdown', 3, '12/10/8', 60, 'Superserie con le croci'),
        ] },
        { day: 2, name: 'Giorno B', focus: 'Schiena e bicipiti', type: 'GYM', minutes: null, exercises: [
          ex('lat-pulldown', 4, '10', 90), ex('seated-cable-row', 3, '10-12', 75), ex('barbell-curl', 3, '10', 60),
          { exerciseKey: null, name: 'Curl concentrato', sets: 3, reps: '12', restSec: 45, notes: null },
        ] },
        { day: 3, name: 'Giorno C', focus: 'Gambe e spalle', type: 'GYM', minutes: null, exercises: [
          ex('squat', 5, '5', 120), ex('leg-press', 3, '12', 90), ex('leg-curl', 3, '12', 60), ex('lateral-raise', 3, '15', 45),
        ] },
      ],
    },
  };
}

function saveImport(content: Json) {
  const sessions = (content.sessions ?? [])
    .map((s: Json) => ({ ...s, exercises: (s.exercises ?? []).filter((e: Json) => String(e.name ?? '').trim()) }))
    .filter((s: Json) => s.exercises.length)
    .slice(0, 7)
    .map((s: Json, i: number) => ({ ...s, day: i + 1, type: 'GYM', minutes: null }));
  if (!sessions.length) fail(422, 'PLAN_IMPORT_EMPTY');
  f.trainingPlan.plan = {
    id: uuid(), createdAt: nowIso(), source: 'IMPORT', model: 'scheda',
    content: { title: content.title || 'La mia scheda', summary: content.summary ?? '', tips: content.tips ?? [], sessions },
  };
  refreshOverview();
  return f.trainingPlan;
}

/** Sessione pronta per la modalità allenamento: registrata per il piano di esempio, calcolata per una scheda caricata. */
function sessionPrep(day: string, requestedPlan?: string) {
  const id = requestedPlan ?? planId();
  if (id === RECORDED_PLAN_ID) return f.sessions[day] ?? fail(404, 'PLAN_NOT_FOUND');
  const plan = f.trainingPlan.plan;
  const s = plan?.id === id ? plan.content.sessions.find((x: Json) => String(x.day) === day) : null;
  if (!s) fail(404, 'PLAN_NOT_FOUND');
  const recent = [...f.workouts].sort((a: Json, b: Json) => b.performedOn.localeCompare(a.performedOn));
  return {
    planId: id, day: s.day, name: s.name, sessionType: 'GYM', minutes: null,
    exercises: s.exercises.map((e: Json) => {
      const w = e.exerciseKey ? recent.find((x: Json) => x.exercises.some((y: Json) => y.exerciseKey === e.exerciseKey)) : null;
      const sets = w?.exercises.find((y: Json) => y.exerciseKey === e.exerciseKey)?.sets;
      return {
        ...e,
        type: f.exercises.find((x: Json) => x.key === e.exerciseKey)?.type ?? 'STRENGTH',
        last: w && sets ? { date: w.performedOn, sets } : null,
        suggestion: null,
      };
    }),
  };
}

function photoEstimate() {
  const pick = (re: RegExp, g: number) => {
    const b = f.baseFoods.find((x: Json) => re.test(x.name));
    return b ? [{ ...portion(b, g), name: `${b.name} (esempio)` }] : [];
  };
  return {
    items: [...pick(/^Pasta di semola \(cotta\)/, 220), ...pick(/^Passata di pomodoro/, 100), ...pick(/^Parmigiano/, 10), ...pick(/^Olio extravergine/, 10)],
    remainingToday: 19,
  };
}

const DEMO_NOTE = '\n\n(Risposta dimostrativa: nella versione completa il coach risponde con l\'AI usando i tuoi dati reali.)';

function chatReply(messages: Json[]) {
  const last = norm(messages[messages.length - 1]?.content ?? '');
  const t = f.overview.targets;
  const w = f.overview.weight;
  const ck = f.checkinLatest?.checkIn;
  let reply: string;
  if (/obiettiv|come sto|andando|progress|peso/.test(last)) {
    reply = `Stai andando bene: sei a **${w?.latestKg} kg**, in calo costante (circa ${Math.abs(t.expectedWeeklyChangeKg)} kg a settimana è il ritmo giusto per non perdere muscolo).\n\n` +
      `- **Calorie**: la settimana scorsa in media ${ck?.nutrition.avgKcal ?? '—'} kcal su ${t.calories}: in linea.\n` +
      `- **Proteine**: ${ck?.nutrition.avgProteinG ?? '—'} g su ${t.proteinG}: aggiungi una fonte proteica a colazione.\n` +
      `- **Allenamenti**: ${ck?.training.sessions ?? '—'} su ${ck?.training.target ?? '—'}, ottima costanza.`;
  } else if (/mangi|cena|pranzo|colazion|spuntin|dopo l.allenamento|pasto/.test(last)) {
    const left = Math.max(0, Math.round(t.calories - f.overview.todayNutrition.kcal));
    const leftP = Math.max(0, Math.round(t.proteinG - f.overview.todayNutrition.proteinG));
    reply = `Oggi ti restano circa **${left} kcal** e **${leftP} g di proteine**. Per stasera:\n\n` +
      '- Salmone al forno con patate e insalata\n- Petto di pollo con verdure grigliate e pane integrale\n- Merluzzo con broccoli e un filo d\'olio\n\n' +
      'Dopo l\'allenamento, se hai fame prima di cena: yogurt greco con una banana.';
  } else if (/allen|eserciz|scheda|palestra|oggi/.test(last)) {
    const next = f.overview.week.next;
    reply = next
      ? `Oggi tocca a **${next.name}** (${next.exercises} esercizi). Parti con 5 minuti di riscaldamento; nella modalità allenamento trovi i carichi della volta scorsa e la progressione suggerita per ogni esercizio.`
      : 'Hai completato le sessioni della settimana: oggi va bene una camminata a passo svelto di 30-40 minuti o un po\' di mobilità.';
  } else {
    reply = 'Posso aiutarti con alimentazione, allenamento e progressi: chiedimi per esempio cosa mangiare stasera, come sta andando il peso o che allenamento fare oggi.';
  }
  return { reply: reply + DEMO_NOTE, remainingToday: 19, proposal: null };
}

// ------------------------------------------------------------------ rotte

type Req = { method: string; path: string; params: Json; body: Json };
type Handler = (req: Req, m: RegExpMatchArray) => Json;

const routes: [string, RegExp, Handler][] = [
  // Accesso: la demo entra sempre con l'account di esempio.
  ['POST', /^\/auth\/(login|refresh)$/, () => loginResponse()],
  ['POST', /^\/auth\/register$/, () => ({ id: f.me.id, email: f.me.email, verificationSent: false })],
  ['POST', /^\/auth\/(logout|verify-email|password\/reset)$/, () => null],
  ['POST', /^\/auth\/password\/forgot$/, () => null],
  ['GET', /^\/users\/me$/, () => f.me],
  ['POST', /^\/users\/me\/password$/, () => loginResponse()],
  ['POST', /^\/users\/me\/verification$/, () => fail(409, 'ALREADY_VERIFIED')],
  ['GET', /^\/users\/me\/consents$/, () => f.consents],
  ['POST', /^\/users\/me\/consents$/, ({ body }) => {
    const key = body.type === 'AI_PROCESSING' ? 'ai' : 'healthData';
    f.consents[key] = { ...f.consents[key], granted: body.granted, at: nowIso() };
    return f.consents;
  }],
  ['GET', /^\/users\/me\/export$/, () => new Blob([JSON.stringify({
    nota: 'Esportazione dimostrativa: nella versione completa contiene tutti i dati del tuo account.',
    profilo: f.profile, misurazioni: f.measurements, allenamenti: f.workouts,
  }, null, 2)], { type: 'application/json' })],
  ['DELETE', /^\/users\/me$/, () => null],

  ['GET', /^\/overview$/, () => f.overview],
  ['GET', /^\/fitness\/profile$/, () => f.profile],
  ['PUT', /^\/fitness\/profile$/, ({ body }) => (f.profile = { ...f.profile, ...body, updatedAt: nowIso() })],
  ['GET', /^\/fitness\/targets$/, () => f.targets],

  ['GET', /^\/measurements$/, ({ params }) => [...f.measurements]
    .sort((a: Json, b: Json) => b.measuredAt.localeCompare(a.measuredAt)).slice(0, Number(params.limit ?? 365))],
  ['GET', /^\/measurements\/trend$/, ({ params }) => f.trend[params.days] ?? f.trend[30]],
  ['POST', /^\/measurements$/, ({ body }) => {
    const m = { waistCm: null, hipCm: null, chestCm: null, weightKg: null, ...body, measuredAt: body.measuredAt ?? nowIso(), id: uuid(), createdAt: nowIso() };
    f.measurements.push(m);
    refreshTrends();
    refreshOverview();
    return m;
  }],
  ['DELETE', /^\/measurements\/([^/]+)$/, (_, m) => {
    const before = f.measurements.length;
    f.measurements = f.measurements.filter((x: Json) => x.id !== m[1]);
    if (f.measurements.length === before) fail(404);
    refreshTrends();
    refreshOverview();
    return null;
  }],

  ['GET', /^\/nutrition\/day$/, ({ params }) => day(params.date ?? TODAY)],
  ['GET', /^\/nutrition\/history$/, ({ params }) => f.history[params.days] ?? f.history[7]],
  ['POST', /^\/nutrition\/entries$/, ({ body }) => addEntry(body)],
  ['DELETE', /^\/nutrition\/entries\/([^/]+)$/, (_, m) => {
    for (const d of Object.values<Json>(f.days)) {
      const i = d.entries.findIndex((e: Json) => e.id === m[1]);
      if (i >= 0) {
        d.entries.splice(i, 1);
        refreshDay(d.date);
        return null;
      }
    }
    return fail(404);
  }],
  ['GET', /^\/nutrition\/foods\/search$/, ({ params }) => search(String(params.q ?? ''))],
  ['GET', /^\/nutrition\/foods\/recent$/, () => f.recentFoods.slice(0, 20)],
  ['GET', /^\/nutrition\/foods\/products\/([^/]+)$/, (_, m) => f.products[decodeURIComponent(m[1])] ?? fail(404, 'PRODUCT_NOT_FOUND')],
  ['POST', /^\/nutrition\/estimate$/, ({ body }) => estimate(String(body.description ?? ''))],
  ['POST', /^\/nutrition\/estimate\/photo$/, () => photoEstimate()],

  ['GET', /^\/nutrition\/plan$/, () => mealPlanState()],
  ['POST', /^\/nutrition\/plan$/, () => mealPlanState()],
  ['GET', /^\/nutrition\/plan\/shopping-list$/, ({ params }) => {
    const raw = params.days === undefined ? [1, 2, 3, 4, 5, 6, 7] : [].concat(params.days).map(Number);
    return shoppingList(raw.filter(d => d >= 1 && d <= 7).sort());
  }],
  ['GET', /^\/nutrition\/plan\/alternatives$/, ({ params }) => f.alternatives[`${params.day}-${params.meal}-${params.item}`] ?? []],
  ['POST', /^\/nutrition\/plan\/swap$/, ({ body }) => {
    replaceInPlan(body.from, body.to, body.day, body.meal ?? null);
    return mealPlanState();
  }],
  ['POST', /^\/nutrition\/plan\/apply$/, ({ body }) => {
    const d = f.mealPlan.plan?.content.days.find((x: Json) => x.day === body.day);
    const meal = d?.meals[body.meal];
    if (!meal) fail(404, 'PLAN_NOT_FOUND');
    return meal.items.map((it: Json) => addEntry({
      eatenOn: body.eatenOn, meal: meal.meal, name: it.name, grams: it.grams, kcal: it.kcal,
      proteinG: it.proteinG, carbsG: it.carbsG, fatG: it.fatG, fiberG: it.fiberG ?? null, source: 'BASE',
    }));
  }],

  ['GET', /^\/training\/exercises$/, () => f.exercises],
  ['GET', /^\/training\/exercises\/used$/, () => f.exercisesUsed],
  ['GET', /^\/training\/workouts$/, ({ params }) => f.workouts
    .filter((w: Json) => (!params.from || w.performedOn >= params.from) && (!params.to || w.performedOn <= params.to))
    .sort((a: Json, b: Json) => b.performedOn.localeCompare(a.performedOn) || b.createdAt.localeCompare(a.createdAt))],
  ['POST', /^\/training\/workouts$/, ({ body }) => {
    const w = workoutFrom(body);
    f.workouts.push(w);
    bumpSummary(w, 1);
    refreshOverview();
    return w;
  }],
  ['DELETE', /^\/training\/workouts\/([^/]+)$/, (_, m) => {
    const w = f.workouts.find((x: Json) => x.id === m[1]);
    if (!w) fail(404);
    f.workouts = f.workouts.filter((x: Json) => x.id !== m[1]);
    bumpSummary(w, -1);
    refreshOverview();
    return null;
  }],
  ['GET', /^\/training\/summary$/, ({ params }) => f.summary[params.weeks] ?? f.summary[8]],
  ['GET', /^\/training\/progress$/, ({ params }) => f.progress[params.exercise] ?? fail(404)],
  ['GET', /^\/training\/plan$/, () => f.trainingPlan],
  // "Nuovo piano" riporta il piano di esempio registrato (anche dopo aver caricato una scheda).
  ['POST', /^\/training\/plan$/, () => {
    f.trainingPlan.plan = structuredClone(fixtures.trainingPlan.plan);
    refreshOverview();
    return f.trainingPlan;
  }],
  ['GET', /^\/training\/plan\/sessions\/(\d+)$/, ({ params }, m) => sessionPrep(m[1], params.planId)],
  ['POST', /^\/training\/plan\/import\/read$/, () => importDraft()],
  ['POST', /^\/training\/plan\/import$/, ({ body }) => saveImport(body)],
  ['GET', /^\/training\/preferences$/, () => f.trainingPreferences],
  ['PUT', /^\/training\/preferences$/, ({ body }) => (f.trainingPreferences = { ...f.trainingPreferences, ...body })],

  ['GET', /^\/checkins\/latest$/, () => f.checkinLatest],
  ['GET', /^\/checkins$/, () => f.checkins],
  ['POST', /^\/checkins\/([\d-]+)\/seen$/, () => {
    if (f.checkinLatest) f.checkinLatest.seen = true;
    return null;
  }],
  ['GET', /^\/coach\/advice\/latest$/, () => f.adviceLatest],
  ['POST', /^\/coach\/advice$/, () => f.adviceLatest],
  ['POST', /^\/coach\/chat$/, ({ body }) => chatReply(body.messages ?? [])],

  // Promemoria push: non disponibili nella demo (servirebbe un server).
  ['GET', /^\/notifications$/, () => ({ ...f.notifications, available: false, publicKey: null })],
  ['PUT', /^\/notifications\/reminders$/, ({ body }) => body],
];

function parse(config: InternalAxiosRequestConfig): Req {
  const url = new URL(config.url ?? '', 'http://demo');
  const params: Json = { ...Object.fromEntries(url.searchParams), ...(config.params ?? {}) };
  let body = config.data;
  if (typeof body === 'string' && body) {
    try {
      body = JSON.parse(body);
    } catch {
      // corpo non JSON: lo si lascia com'è
    }
  }
  return { method: (config.method ?? 'get').toUpperCase(), path: url.pathname, params, body: body ?? {} };
}

export const demoAdapter: AxiosAdapter = async config => {
  const req = parse(config);
  // Un attimo di attesa, come una rete vera: gli stati di caricamento restano visibili.
  await new Promise(r => setTimeout(r, req.path.startsWith('/coach/chat') || /estimate|import\/read/.test(req.path) ? 900 : 120));

  let status = 200;
  let data: Json = null;
  try {
    const route = routes.find(([m, re]) => m === req.method && re.test(req.path));
    if (!route) {
      console.warn('[demo] chiamata non simulata:', req.method, req.path);
      fail(404, 'DEMO_NOT_AVAILABLE');
    }
    data = route![2](req, req.path.match(route![1])!);
    if (data === null || data === undefined) status = req.method === 'POST' && /forgot/.test(req.path) ? 202 : 204;
    else if (req.method === 'POST' && /\/(entries|measurements|workouts|import)$/.test(req.path)) status = 201;
    // Copia: l'app non deve poter modificare lo stato della demo per riferimento.
    if (data !== null && !(data instanceof Blob)) data = structuredClone(data);
  } catch (err) {
    if (!(err instanceof HttpError)) throw err;
    const response: AxiosResponse = { data: err.body, status: err.status, statusText: '', headers: new AxiosHeaders(), config, request: null };
    throw new AxiosError(`Request failed with status code ${err.status}`,
      err.status >= 500 ? AxiosError.ERR_BAD_RESPONSE : AxiosError.ERR_BAD_REQUEST, config, null, response);
  }
  return { data, status, statusText: 'OK', headers: new AxiosHeaders(), config, request: null };
};

export const demoToday = TODAY;
