-- Da qui in poi il peso "attuale" è l'ultima misurazione con il peso;
-- fitness_profiles.weight_kg ne è una copia tenuta allineata dall'applicazione.

-- 1. Profili esistenti senza alcuna misurazione del peso: il peso del profilo
--    diventa la prima misurazione, datata all'ultimo aggiornamento del profilo.
INSERT INTO body_measurements (id, user_id, measured_at, weight_kg, created_at)
SELECT gen_random_uuid(), fp.user_id, fp.updated_at, fp.weight_kg, now()
FROM fitness_profiles fp
WHERE NOT EXISTS (
    SELECT 1 FROM body_measurements bm
    WHERE bm.user_id = fp.user_id AND bm.weight_kg IS NOT NULL
);

-- 2. Profili con misurazioni: allinea il peso del profilo all'ultima misurazione.
UPDATE fitness_profiles fp
SET weight_kg = latest.weight_kg
FROM (
    SELECT DISTINCT ON (user_id) user_id, weight_kg
    FROM body_measurements
    WHERE weight_kg IS NOT NULL
    ORDER BY user_id, measured_at DESC
) latest
WHERE latest.user_id = fp.user_id
  AND fp.weight_kg <> latest.weight_kg
  AND latest.weight_kg BETWEEN 20 AND 500;
