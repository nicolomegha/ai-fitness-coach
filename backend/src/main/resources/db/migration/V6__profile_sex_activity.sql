-- Dati necessari per stimare il fabbisogno calorico (formula Mifflin-St Jeor).
--
-- sex: sesso biologico, entra nella formula del metabolismo basale.
-- activity_level: attività della vita quotidiana (lavoro, spostamenti), ESCLUSI gli allenamenti,
--   che sono già contati da training_days_per_week.
--
-- Nullable: i profili creati prima di questa versione non li hanno. L'API li richiede per ogni
-- nuovo salvataggio; finché mancano, gli obiettivi rispondono 409 PROFILE_INCOMPLETE.

ALTER TABLE fitness_profiles
    ADD COLUMN sex VARCHAR(10),
    ADD COLUMN activity_level VARCHAR(20),
    ADD CONSTRAINT chk_fitness_sex
        CHECK (sex IS NULL OR sex IN ('MALE', 'FEMALE')),
    ADD CONSTRAINT chk_fitness_activity_level
        CHECK (activity_level IS NULL OR activity_level IN ('SEDENTARY', 'LIGHT', 'ACTIVE', 'VERY_ACTIVE'));
