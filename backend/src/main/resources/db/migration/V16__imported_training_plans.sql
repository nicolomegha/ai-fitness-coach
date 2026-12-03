-- Schede di allenamento caricate dall'utente (es. quella della sua palestra): nuova origine IMPORT.
ALTER TABLE training_plans DROP CONSTRAINT chk_training_plans_source;
ALTER TABLE training_plans ADD CONSTRAINT chk_training_plans_source CHECK (source IN ('AI', 'RULES', 'IMPORT'));
