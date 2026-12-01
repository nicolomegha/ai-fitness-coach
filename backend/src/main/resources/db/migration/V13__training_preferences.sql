-- Preferenze di allenamento scelte dall'utente: tipi (anche combinati) con i giorni dedicati a ciascuno,
-- attrezzatura disponibile e durata della sessione. Il piano settimanale viene costruito su queste scelte.
CREATE TABLE training_preferences (
    user_id UUID PRIMARY KEY,
    -- JSON: [{"type":"GYM","days":3},{"type":"RUNNING","days":2}]
    activities TEXT NOT NULL,
    -- Testo libero per il tipo OTHER (es. "boxe", "tennis")
    other_activity VARCHAR(60),
    -- Elenco separato da virgole: GYM, DUMBBELLS, KETTLEBELL, BANDS, BAR, BIKE, POOL
    equipment VARCHAR(200) NOT NULL,
    session_minutes INTEGER NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_training_preferences_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT chk_training_preferences_minutes CHECK (session_minutes IN (20, 30, 45, 60, 90))
);
