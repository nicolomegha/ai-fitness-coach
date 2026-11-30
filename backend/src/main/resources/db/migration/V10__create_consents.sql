-- Registro dei consensi (GDPR): ogni scelta dell'utente è una riga nuova, mai modificata, con la
-- versione dell'informativa privacy in vigore. Lo stato attuale è l'ultima riga per tipo.
--
-- HEALTH_DATA: consenso esplicito al trattamento dei dati relativi alla salute (art. 9.2.a GDPR),
--   necessario per usare l'app.
-- AI_PROCESSING: consenso facoltativo all'invio di dati a Groq (USA) per le funzioni AI.

CREATE TABLE consents (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    type VARCHAR(20) NOT NULL,
    granted BOOLEAN NOT NULL,
    policy_version VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_consents_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT chk_consents_type CHECK (type IN ('HEALTH_DATA', 'AI_PROCESSING'))
);

CREATE INDEX idx_consents_user_type_created ON consents (user_id, type, created_at DESC);
