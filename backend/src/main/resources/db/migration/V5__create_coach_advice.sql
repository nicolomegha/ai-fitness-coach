-- Consigli generati dal coach AI: conservati per mostrarli di nuovo senza rigenerarli
-- (ogni generazione ha un costo) e per applicare un intervallo minimo tra due richieste.
CREATE TABLE coach_advice (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL,
    model VARCHAR(64) NOT NULL,
    -- Consiglio strutturato (CoachAdvice) serializzato in JSON.
    content TEXT NOT NULL
);

CREATE INDEX coach_advice_user_date ON coach_advice(user_id, created_at DESC);
