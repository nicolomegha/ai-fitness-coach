CREATE EXTENSION IF NOT EXISTS pgcrypto;
CREATE TABLE users (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
 email VARCHAR(254) NOT NULL UNIQUE,
 password_hash VARCHAR(255) NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 CONSTRAINT email_lowercase CHECK (email = lower(email))
);
CREATE TABLE user_profiles (
 user_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
 birth_date DATE NOT NULL,
 height_cm NUMERIC(5,2) NOT NULL CHECK(height_cm > 0 AND height_cm <= 300),
 onboarding_completed_at TIMESTAMPTZ
);
CREATE TABLE user_goals (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
 user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
 goal_type VARCHAR(32) NOT NULL CHECK(goal_type IN ('WEIGHT_LOSS','BODY_RECOMPOSITION','GENERAL_FITNESS')),
 target_weight_kg NUMERIC(6,2) CHECK(target_weight_kg > 0),
 status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' CHECK(status IN ('ACTIVE','COMPLETED','CANCELLED')),
 created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX one_active_goal_per_user ON user_goals(user_id) WHERE status='ACTIVE';
CREATE TABLE training_preferences (
 user_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
 experience_level VARCHAR(20) NOT NULL CHECK(experience_level IN ('BEGINNER','INTERMEDIATE','ADVANCED')),
 training_location VARCHAR(20) NOT NULL CHECK(training_location IN ('HOME','GYM','BOTH')),
 days_per_week SMALLINT NOT NULL CHECK(days_per_week BETWEEN 1 AND 7),
 minutes_per_session SMALLINT NOT NULL CHECK(minutes_per_session BETWEEN 10 AND 240)
);
CREATE TABLE body_measurements (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
 user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
 measured_at TIMESTAMPTZ NOT NULL,
 weight_kg NUMERIC(6,2) CHECK(weight_kg > 0),
 waist_cm NUMERIC(6,2) CHECK(waist_cm > 0),
 hip_cm NUMERIC(6,2) CHECK(hip_cm > 0),
 chest_cm NUMERIC(6,2) CHECK(chest_cm > 0),
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 CONSTRAINT some_measurement CHECK(num_nonnulls(weight_kg,waist_cm,hip_cm,chest_cm)>0)
);
CREATE INDEX measurements_user_date ON body_measurements(user_id, measured_at DESC);
