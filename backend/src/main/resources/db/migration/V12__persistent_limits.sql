-- Limiti salvati nel database invece che in memoria: resistono ai riavvii e valgono con più istanze del backend.

-- Quote giornaliere delle funzioni AI per utente (giorno secondo il fuso di Roma).
CREATE TABLE daily_usage (
    user_id UUID NOT NULL,
    feature VARCHAR(30) NOT NULL,
    day DATE NOT NULL,
    count INTEGER NOT NULL,

    CONSTRAINT pk_daily_usage PRIMARY KEY (user_id, feature, day),
    CONSTRAINT fk_daily_usage_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT chk_daily_usage_count CHECK (count >= 0)
);

-- Tentativi (login sbagliati, registrazioni, email richieste) per finestra scorrevole.
-- key_hash: SHA-256 della chiave (contiene email o indirizzo IP), così il registro non conserva dati in chiaro.
CREATE TABLE auth_attempts (
    id BIGSERIAL PRIMARY KEY,
    key_hash VARCHAR(64) NOT NULL,
    attempted_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_auth_attempts_key_time ON auth_attempts (key_hash, attempted_at);
CREATE INDEX idx_auth_attempts_time ON auth_attempts (attempted_at);
