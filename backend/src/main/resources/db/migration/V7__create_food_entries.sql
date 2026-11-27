-- Diario alimentare: ogni riga è un alimento mangiato in un pasto di un giorno.
--
-- I valori nutrizionali sono quelli della porzione mangiata (non per 100 g), così il totale del
-- giorno è una semplice somma e la riga resta corretta anche se la fonte cambia in futuro.
-- grams è facoltativo: un inserimento manuale può indicare solo la porzione ("1 piatto").
-- source: BASE (elenco interno), OFF (Open Food Facts, source_ref = codice a barre),
--         AI (stima da descrizione), MANUAL.

CREATE TABLE food_entries (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    eaten_on DATE NOT NULL,
    meal VARCHAR(20) NOT NULL,
    name VARCHAR(200) NOT NULL,
    brand VARCHAR(120),
    grams NUMERIC(6,1),
    kcal NUMERIC(6,1) NOT NULL,
    protein_g NUMERIC(6,1) NOT NULL,
    carbs_g NUMERIC(6,1) NOT NULL,
    fat_g NUMERIC(6,1) NOT NULL,
    fiber_g NUMERIC(6,1),
    source VARCHAR(10) NOT NULL,
    source_ref VARCHAR(64),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_food_entries_user
        FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT chk_food_meal
        CHECK (meal IN ('BREAKFAST', 'LUNCH', 'DINNER', 'SNACK')),
    CONSTRAINT chk_food_source
        CHECK (source IN ('BASE', 'OFF', 'AI', 'MANUAL')),
    CONSTRAINT chk_food_grams
        CHECK (grams IS NULL OR grams BETWEEN 0.1 AND 5000),
    CONSTRAINT chk_food_kcal
        CHECK (kcal BETWEEN 0 AND 10000),
    CONSTRAINT chk_food_macros
        CHECK (protein_g BETWEEN 0 AND 1000 AND carbs_g BETWEEN 0 AND 1000 AND fat_g BETWEEN 0 AND 1000
               AND (fiber_g IS NULL OR fiber_g BETWEEN 0 AND 1000)),
    CONSTRAINT chk_food_eaten_on
        CHECK (eaten_on >= DATE '2000-01-01')
);

-- Lettura tipica: i pasti di un utente in un giorno o in un intervallo di giorni.
CREATE INDEX idx_food_entries_user_day ON food_entries (user_id, eaten_on);
