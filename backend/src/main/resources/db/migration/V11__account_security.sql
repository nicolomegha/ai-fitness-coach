-- Sicurezza degli account: verifica dell'email, recupero password, sessioni lunghe con rinnovo.

-- email_verified_at: NULL finché l'utente non apre il link di conferma (o un link di recupero password).
-- password_changed_at: i token di accesso emessi prima non valgono più.
ALTER TABLE users
    ADD COLUMN email_verified_at TIMESTAMPTZ,
    ADD COLUMN password_changed_at TIMESTAMPTZ;

-- Token monouso inviati per email. Si salva solo l'hash SHA-256: chi legge il database non può usarli.
CREATE TABLE one_time_tokens (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    purpose VARCHAR(20) NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    used_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_one_time_tokens_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT chk_one_time_tokens_purpose CHECK (purpose IN ('EMAIL_VERIFY', 'PASSWORD_RESET')),
    CONSTRAINT uq_one_time_tokens_hash UNIQUE (token_hash)
);

CREATE INDEX idx_one_time_tokens_user ON one_time_tokens (user_id, purpose);

-- Token di rinnovo della sessione (cookie HttpOnly). Ruotano a ogni uso; tutti quelli nati dallo stesso login
-- condividono family_id: se uno già usato viene ripresentato (furto), si revoca l'intera famiglia.
CREATE TABLE refresh_tokens (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    family_id UUID NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_refresh_tokens_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT uq_refresh_tokens_hash UNIQUE (token_hash)
);

CREATE INDEX idx_refresh_tokens_user ON refresh_tokens (user_id);
CREATE INDEX idx_refresh_tokens_family ON refresh_tokens (family_id);
