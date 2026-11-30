-- Preferenze alimentari nel profilo e piani alimentari settimanali.
--
-- diet_type: OMNIVORE, PESCATARIAN, VEGETARIAN, VEGAN.
-- excluded_foods: codici separati da virgola fra LACTOSE, GLUTEN, NUTS, EGGS, FISH, SHELLFISH, SOY
--   (stringa vuota = nessuna esclusione).
-- meals_per_day: 3, 4 o 5.
-- I profili esistenti ricevono i valori predefiniti.

ALTER TABLE fitness_profiles
    ADD COLUMN diet_type VARCHAR(20) NOT NULL DEFAULT 'OMNIVORE',
    ADD COLUMN excluded_foods VARCHAR(100) NOT NULL DEFAULT '',
    ADD COLUMN meals_per_day INTEGER NOT NULL DEFAULT 4,
    ADD CONSTRAINT chk_fitness_diet_type
        CHECK (diet_type IN ('OMNIVORE', 'PESCATARIAN', 'VEGETARIAN', 'VEGAN')),
    ADD CONSTRAINT chk_fitness_meals_per_day
        CHECK (meals_per_day BETWEEN 3 AND 5);

-- Piano alimentare settimanale in JSON (vedi MealPlanContent); il più recente è quello attivo.
CREATE TABLE meal_plans (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    source VARCHAR(10) NOT NULL,
    model VARCHAR(60) NOT NULL,
    content TEXT NOT NULL,

    CONSTRAINT fk_meal_plans_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT chk_meal_plans_source CHECK (source IN ('AI', 'RULES'))
);

CREATE INDEX idx_meal_plans_user_created ON meal_plans (user_id, created_at DESC);
