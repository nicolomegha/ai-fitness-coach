-- Diario allenamenti e piano settimanale.
--
-- training_plans: piano generato (dall'AI o a regole) in JSON; il piano attivo è il più recente.
-- workouts: una sessione svolta; plan_id/plan_day la collegano alla sessione del piano che ha seguito.
-- workout_sets: una serie. Forza: reps + weight_kg (weight_kg NULL = corpo libero).
--   Cardio: duration_sec e/o distance_km. exercise_key è la chiave del catalogo interno,
--   NULL per esercizi scritti dall'utente.

CREATE TABLE training_plans (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    source VARCHAR(10) NOT NULL,
    model VARCHAR(60) NOT NULL,
    content TEXT NOT NULL,

    CONSTRAINT fk_training_plans_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT chk_training_plans_source CHECK (source IN ('AI', 'RULES'))
);

CREATE INDEX idx_training_plans_user_created ON training_plans (user_id, created_at DESC);

CREATE TABLE workouts (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    performed_on DATE NOT NULL,
    title VARCHAR(100) NOT NULL,
    duration_min INTEGER,
    perceived_effort INTEGER,
    notes VARCHAR(500),
    plan_id UUID,
    plan_day INTEGER,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_workouts_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    -- Se il piano viene eliminato l'allenamento resta, senza collegamento.
    CONSTRAINT fk_workouts_plan FOREIGN KEY (plan_id) REFERENCES training_plans(id) ON DELETE SET NULL,
    CONSTRAINT chk_workouts_duration CHECK (duration_min IS NULL OR duration_min BETWEEN 1 AND 600),
    CONSTRAINT chk_workouts_effort CHECK (perceived_effort IS NULL OR perceived_effort BETWEEN 1 AND 10),
    CONSTRAINT chk_workouts_plan_day CHECK (plan_day IS NULL OR plan_day BETWEEN 1 AND 7),
    CONSTRAINT chk_workouts_performed_on CHECK (performed_on >= DATE '2000-01-01')
);

CREATE INDEX idx_workouts_user_day ON workouts (user_id, performed_on);

CREATE TABLE workout_sets (
    id UUID PRIMARY KEY,
    workout_id UUID NOT NULL,
    position INTEGER NOT NULL,
    exercise_key VARCHAR(60),
    exercise_name VARCHAR(100) NOT NULL,
    reps INTEGER,
    weight_kg NUMERIC(5,1),
    duration_sec INTEGER,
    distance_km NUMERIC(5,2),

    CONSTRAINT fk_workout_sets_workout FOREIGN KEY (workout_id) REFERENCES workouts(id) ON DELETE CASCADE,
    CONSTRAINT chk_sets_reps CHECK (reps IS NULL OR reps BETWEEN 1 AND 1000),
    CONSTRAINT chk_sets_weight CHECK (weight_kg IS NULL OR weight_kg BETWEEN 0 AND 1000),
    CONSTRAINT chk_sets_duration CHECK (duration_sec IS NULL OR duration_sec BETWEEN 1 AND 86400),
    CONSTRAINT chk_sets_distance CHECK (distance_km IS NULL OR distance_km BETWEEN 0 AND 1000),
    -- Ogni serie misura qualcosa: ripetizioni oppure tempo/distanza.
    CONSTRAINT chk_sets_measure CHECK (reps IS NOT NULL OR duration_sec IS NOT NULL OR distance_km IS NOT NULL)
);

CREATE INDEX idx_workout_sets_workout ON workout_sets (workout_id, position);
