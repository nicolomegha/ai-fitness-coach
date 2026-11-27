-- Pulizia dello schema iniziale.
--
-- V1 aveva creato user_profiles, user_goals e training_preferences, mai usate dal codice:
-- il profilo vive in fitness_profiles (V2), con valori ammessi diversi
-- (es. obiettivi MAINTENANCE/MUSCLE_GAIN contro BODY_RECOMPOSITION/GENERAL_FITNESS).
-- Le rimuoviamo per avere un'unica fonte di verità.
-- body_measurements resta: servirà per l'API delle misurazioni.

DROP TABLE IF EXISTS user_profiles;
DROP TABLE IF EXISTS user_goals;
DROP TABLE IF EXISTS training_preferences;

-- Il profilo si salva solo completo (tutti i campi sono obbligatori nella richiesta API):
-- il database ora lo garantisce.
ALTER TABLE fitness_profiles
    ALTER COLUMN height_cm SET NOT NULL,
    ALTER COLUMN weight_kg SET NOT NULL,
    ALTER COLUMN birth_date SET NOT NULL,
    ALTER COLUMN fitness_goal SET NOT NULL,
    ALTER COLUMN experience_level SET NOT NULL,
    ALTER COLUMN training_days_per_week SET NOT NULL;

-- Limite inferiore fisso sulla data di nascita. L'età minima (18 anni) dipende dalla data
-- odierna, quindi è verificata dall'applicazione e non da un CHECK.
ALTER TABLE fitness_profiles
    ADD CONSTRAINT chk_fitness_birth_date CHECK (birth_date >= DATE '1900-01-01');

-- Ridondante: il vincolo UNIQUE su user_id crea già un indice.
DROP INDEX IF EXISTS idx_fitness_profiles_user_id;
