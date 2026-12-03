import axios from 'axios';
import { describe, expect, it } from 'vitest';
import { demoAdapter, demoToday } from './fakeApi';

// Client separato: il finto backend si prova come lo usa l'app, passando da axios.
const api = axios.create({ baseURL: '/api/v1', adapter: demoAdapter });

describe('finto backend della demo', () => {
  it('entra sempre con l\'account di esempio', async () => {
    const { data } = await api.post('/auth/refresh');
    expect(data.email).toBe('demo@formaai.test');
    const payload = JSON.parse(atob(data.accessToken.split('.')[1].replace(/-/g, '+').replace(/_/g, '/')));
    expect(payload.exp * 1000).toBeGreaterThan(Date.now());
  });

  it('un pasto aggiunto aggiorna diario e panoramica, e si può togliere', async () => {
    const before = (await api.get('/overview')).data.todayNutrition.kcal;
    const { status, data: entry } = await api.post('/nutrition/entries', {
      eatenOn: demoToday, meal: 'DINNER', name: 'Mela', grams: 180, kcal: 94, proteinG: 0.5, carbsG: 25, fatG: 0.3, source: 'BASE',
    });
    expect(status).toBe(201);
    expect((await api.get('/overview')).data.todayNutrition.kcal).toBeCloseTo(before + 94, 1);
    expect((await api.get('/nutrition/day', { params: { date: demoToday } })).data.entries.some((e: { id: string }) => e.id === entry.id)).toBe(true);

    expect((await api.delete(`/nutrition/entries/${entry.id}`)).status).toBe(204);
    expect((await api.get('/overview')).data.todayNutrition.kcal).toBeCloseTo(before, 1);
  });

  it('un allenamento del piano segna la sessione come fatta', async () => {
    const plan = (await api.get('/training/plan')).data;
    const session = plan.plan.content.sessions.find((s: { day: number }) => !plan.completedPlanDays.includes(s.day));
    await api.post('/training/workouts', {
      performedOn: demoToday, title: session.name, durationMin: 50, planId: plan.plan.id, planDay: session.day,
      sets: [{ exerciseKey: 'squat', exerciseName: 'Squat', reps: 10, weightKg: 60 }],
    });
    const after = (await api.get('/training/plan')).data;
    expect(after.completedPlanDays).toContain(session.day);
    expect(after.sessionsThisWeek).toBe(plan.sessionsThisWeek + 1);
  });

  it('lista della spesa: unisce i giorni scelti e somma le quantità', async () => {
    const one = (await api.get('/nutrition/plan/shopping-list', { params: { days: [1] } })).data;
    const two = (await api.get('/nutrition/plan/shopping-list', { params: { days: [1, 2] } })).data;
    const grams = (l: { groups: { items: { grams: number }[] }[] }) => l.groups.flatMap(g => g.items).reduce((s, i) => s + i.grams, 0);
    expect(grams(two)).toBeGreaterThan(grams(one));
    expect(two.days).toEqual([1, 2]);
  });

  it('ricerca alimenti nel browser, chat dimostrativa, errori come il backend', async () => {
    const found = (await api.get('/nutrition/foods/search', { params: { q: 'riso' } })).data;
    expect(found.base.length).toBeGreaterThan(0);
    const chat = (await api.post('/coach/chat', { messages: [{ role: 'user', content: 'Come sto andando?' }] })).data;
    expect(chat.reply).toContain('Risposta dimostrativa');
    await expect(api.get('/nutrition/foods/products/0000000000000')).rejects.toMatchObject({ response: { status: 404 } });
    await expect(api.get('/non-esiste')).rejects.toMatchObject({ response: { status: 404, data: { error: 'DEMO_NOT_AVAILABLE' } } });
  });

  it('scheda della palestra: bozza di esempio, salvataggio come piano attivo e sessione pronta', async () => {
    const { draft } = (await api.post('/training/plan/import/read', { text: 'Panca 4x10' })).data;
    expect(draft.sessions.length).toBe(3);
    const saved = await api.post('/training/plan/import', { ...draft, title: 'La mia scheda' });
    expect(saved.status).toBe(201);
    expect(saved.data.plan.source).toBe('IMPORT');
    const prep = (await api.get('/training/plan/sessions/1', { params: { planId: saved.data.plan.id } })).data;
    expect(prep.exercises[0].exerciseKey).toBe('bench-press');
    expect(prep.exercises[0].last?.sets.length).toBeGreaterThan(0);
    expect((await api.get('/overview')).data.week.next.planId).toBe(saved.data.plan.id);
    await expect(api.post('/training/plan/import', { sessions: [] })).rejects.toMatchObject({ response: { status: 422 } });
    // "Nuovo piano" riporta il piano di esempio.
    expect((await api.post('/training/plan')).data.plan.source).not.toBe('IMPORT');
  });
});
