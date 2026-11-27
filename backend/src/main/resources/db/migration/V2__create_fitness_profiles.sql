
CREATE TABLE fitness_profiles (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL UNIQUE,

    height_cm INTEGER,
    weight_kg NUMERIC(5,2),
    birth_date DATE,

    fitness_goal VARCHAR(30),
    experience_level VARCHAR(30),
    training_days_per_week INTEGER,

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_fitness_profiles_user
        FOREIGN KEY (user_id)
        REFERENCES users(id)
        ON DELETE CASCADE,

    CONSTRAINT chk_fitness_height
        CHECK (height_cm IS NULL OR height_cm BETWEEN 50 AND 250),

    CONSTRAINT chk_fitness_weight
        CHECK (weight_kg IS NULL OR weight_kg BETWEEN 20 AND 500),

    CONSTRAINT chk_fitness_training_days
        CHECK (
            training_days_per_week IS NULL
            OR training_days_per_week BETWEEN 0 AND 7
        ),

    CONSTRAINT chk_fitness_goal
        CHECK (
            fitness_goal IS NULL
            OR fitness_goal IN (
                'WEIGHT_LOSS',
                'MAINTENANCE',
                'MUSCLE_GAIN'
            )
        ),

    CONSTRAINT chk_fitness_experience
        CHECK (
            experience_level IS NULL
            OR experience_level IN (
                'BEGINNER',
                'INTERMEDIATE',
                'ADVANCED'
            )
        )
);

CREATE INDEX idx_fitness_profiles_user_id
    ON fitness_profiles(user_id);
