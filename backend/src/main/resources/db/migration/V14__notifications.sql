-- Notifiche push (promemoria). Un utente può avere più dispositivi; l'endpoint identifica il browser.
CREATE TABLE push_subscriptions (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    endpoint VARCHAR(1000) NOT NULL,
    p256dh VARCHAR(200) NOT NULL,
    auth VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_success_at TIMESTAMPTZ,

    CONSTRAINT fk_push_subscriptions_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT uq_push_subscriptions_endpoint UNIQUE (endpoint)
);

CREATE INDEX idx_push_subscriptions_user ON push_subscriptions (user_id);

-- Promemoria scelti dall'utente. Orari nel fuso dell'utente; last_* evitano doppi invii nello stesso giorno.
CREATE TABLE reminder_settings (
    user_id UUID PRIMARY KEY,
    timezone VARCHAR(50) NOT NULL,
    diary_enabled BOOLEAN NOT NULL,
    diary_time TIME NOT NULL,
    workout_enabled BOOLEAN NOT NULL,
    -- Giorni ISO separati da virgole (1 = lunedì ... 7 = domenica)
    workout_days VARCHAR(20) NOT NULL,
    workout_time TIME NOT NULL,
    weigh_enabled BOOLEAN NOT NULL,
    weigh_day INTEGER NOT NULL,
    weigh_time TIME NOT NULL,
    last_diary DATE,
    last_workout DATE,
    last_weigh DATE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_reminder_settings_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT chk_reminder_weigh_day CHECK (weigh_day BETWEEN 1 AND 7)
);
