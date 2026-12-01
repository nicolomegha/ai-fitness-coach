-- Check-in settimanale: riepilogo della settimana conclusa (lunedì-domenica), salvato la prima volta che viene
-- calcolato, così la storia resta stabile anche se poi si correggono dati vecchi.
CREATE TABLE weekly_checkins (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    week_start DATE NOT NULL,
    content TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    seen_at TIMESTAMPTZ,

    CONSTRAINT fk_weekly_checkins_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT uq_weekly_checkins_week UNIQUE (user_id, week_start)
);

-- Promemoria del check-in: il lunedì alle 9 (fuso dell'utente).
ALTER TABLE reminder_settings
    ADD COLUMN checkin_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN last_checkin DATE;
