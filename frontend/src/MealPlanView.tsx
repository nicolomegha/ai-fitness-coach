import { useCallback, useEffect, useState } from 'react';
import { Check, ChefHat, Dumbbell, Lightbulb, Plus, RefreshCw } from 'lucide-react';
import { statusOf, type Session } from './auth';
import { applyMeal, fetchMealPlan, generateMealPlan, mealPlanErrorText, type MealPlanState, type PlanDay } from './mealPlan';
import { fmt, fmt1, isoDate } from './nutrition';

type Props = {
  session: Session;
  onUnauthorized: () => void;
  /** Dopo aver aggiunto un pasto al diario: il diario si ricarica. */
  onApplied: () => void;
};

/** Menu settimanale consigliato: 7 giorni, pasti con alimenti e grammi, "aggiungi al diario di oggi". */
export function MealPlanView({ session, onUnauthorized, onApplied }: Props) {
  const [state, setState] = useState<MealPlanState | null>(null);
  const [day, setDay] = useState(1);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [added, setAdded] = useState<string | null>(null);

  const fail = useCallback(
    (err: unknown) => {
      if (statusOf(err) === 401) onUnauthorized();
      else setError(mealPlanErrorText(err));
    },
    [onUnauthorized],
  );

  useEffect(() => {
    fetchMealPlan(session.token)
      .then(s => {
        setState(s);
        setDay(s.today);
      })
      .catch(fail);
  }, [session.token, fail]);

  async function generate() {
    setBusy(true);
    setError('');
    setAdded(null);
    try {
      const s = await generateMealPlan(session.token);
      setState(s);
      setDay(s.today);
    } catch (err) {
      fail(err);
    } finally {
      setBusy(false);
    }
  }

  async function add(planId: string, mealIndex: number) {
    setError('');
    try {
      await applyMeal(session.token, planId, day, mealIndex, isoDate(new Date()));
      setAdded(`${day}-${mealIndex}`);
      onApplied();
    } catch (err) {
      fail(err);
    }
  }

  const plan = state?.plan ?? null;
  const current: PlanDay | undefined = plan?.content.days.find(d => d.day === day);

  return (
    <section className="card coach meal-plan" aria-labelledby="meal-plan-title">
      <div className="card-head">
        <h3 id="meal-plan-title">
          <ChefHat size={18} aria-hidden="true" /> Menu settimanale
        </h3>
        {plan && (
          <span className="card-sub">
            <span className="coach-badge">{plan.source === 'AI' ? 'AI' : 'Automatico'}</span>
            {new Date(plan.createdAt).toLocaleDateString('it-IT', { day: 'numeric', month: 'short' })}
          </span>
        )}
      </div>

      {state === null && !error && <p className="muted">Carico il menu…</p>}

      {state && !plan && !busy && (
        <p className="coach-intro muted">
          Un menu di 7 giorni costruito sulle tue calorie e proteine obiettivo, sul tipo di dieta, sulle esclusioni e sui
          pasti al giorno del profilo; nei giorni di allenamento un po' più di carboidrati.
        </p>
      )}

      {busy && (
        <div className="coach-thinking" role="status">
          <span className="dot-pulse" aria-hidden="true" /> Preparo il menu della settimana…
        </div>
      )}

      {plan && current && !busy && (
        <>
          <p className="coach-summary">{plan.content.title}</p>
          {plan.content.summary && <p className="muted">{plan.content.summary}</p>}

          <div className="segmented day-picker" role="tablist" aria-label="Giorno del menu">
            {plan.content.days.map(d => (
              <button
                key={d.day}
                type="button"
                role="tab"
                aria-selected={d.day === day}
                aria-label={`${d.label}${d.training ? ', allenamento' : ''}${d.day === state!.today ? ', oggi' : ''}`}
                onClick={() => {
                  setDay(d.day);
                  setAdded(null);
                }}
              >
                {d.label.slice(0, 3)}
                {d.training && <Dumbbell size={12} aria-hidden="true" />}
                {d.day === state!.today && <span className="today-dot" aria-hidden="true" />}
              </button>
            ))}
          </div>

          <div className="plan-day-head" role="tabpanel" aria-label={current.label}>
            <div>
              <strong>{current.label}</strong>
              <span className="muted-note"> · {current.training ? 'giorno di allenamento' : 'riposo'}</span>
            </div>
            <span className="tile-sub">
              {fmt(current.totals.kcal)} kcal su {fmt(current.targetKcal)} · proteine {fmt(current.totals.proteinG)} /{' '}
              {fmt(current.targetProteinG)} g · C {fmt(current.totals.carbsG)} g · G {fmt(current.totals.fatG)} g
            </span>
          </div>

          <div className="plan-meals">
            {current.meals.map((m, i) => {
              const key = `${current.day}-${i}`;
              return (
                <article key={key} className="plan-meal" aria-labelledby={`plan-meal-${key}`}>
                  <div className="plan-meal-head">
                    <h4 id={`plan-meal-${key}`}>{m.name}</h4>
                    <span className="muted-note">
                      {fmt(m.totals.kcal)} kcal · P {fmt1(m.totals.proteinG)} g
                    </span>
                  </div>
                  <ul>
                    {m.items.map(f => (
                      <li key={f.name}>
                        <span>{f.name}</span>
                        <span className="plan-food-grams">{fmt(f.grams)} g</span>
                        <span className="muted-note">{fmt(f.kcal)} kcal</span>
                      </li>
                    ))}
                  </ul>
                  <button
                    type="button"
                    className="tile-action"
                    onClick={() => void add(plan.id, i)}
                    disabled={added === key}
                    aria-label={`Aggiungi ${m.name} di ${current.label} al diario di oggi`}
                  >
                    {added === key ? (
                      <>
                        <Check size={14} /> Aggiunto al diario di oggi
                      </>
                    ) : (
                      <>
                        <Plus size={14} /> Aggiungi al diario di oggi
                      </>
                    )}
                  </button>
                </article>
              );
            })}
          </div>

          {plan.content.tips.length > 0 && (
            <ul className="coach-suggestions plan-tips">
              {plan.content.tips.map(t => (
                <li key={t}>
                  <Lightbulb size={16} aria-hidden="true" />
                  <div>{t}</div>
                </li>
              ))}
            </ul>
          )}
        </>
      )}

      {error && (
        <div role="alert" className="status error">
          {error}
        </div>
      )}
      <div className="coach-actions">
        <button type="button" className="secondary compact" onClick={() => void generate()} disabled={busy || state === null}>
          <RefreshCw size={15} /> {plan ? 'Nuovo menu' : 'Crea il mio menu'}
        </button>
      </div>
      <p className="coach-disclaimer">
        {plan?.source === 'AI'
          ? 'Menu scelto dall\'AI (Groq) tra gli alimenti di base; calorie e macronutrienti sono calcolati dall\'app.'
          : 'Menu costruito con regole dagli alimenti di base; con la chiave Groq attiva i piatti li sceglie l\'AI.'}{' '}
        È un esempio orientativo per adulti in salute, non una dieta prescritta: per patologie, gravidanza o dubbi rivolgiti a
        un medico o a un nutrizionista.
      </p>
    </section>
  );
}
