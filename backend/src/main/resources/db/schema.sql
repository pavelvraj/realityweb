CREATE TABLE IF NOT EXISTS rw_schema_version (
    version INTEGER PRIMARY KEY,
    applied_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS rw_users (
    id BIGSERIAL PRIMARY KEY,
    username VARCHAR(80) NOT NULL UNIQUE,
    email VARCHAR(254) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    role VARCHAR(16) NOT NULL CHECK (role IN ('ADMIN', 'USER')),
    language VARCHAR(2) NOT NULL DEFAULT 'cs' CHECK (language IN ('cs', 'en')),
    mfa_enabled BOOLEAN NOT NULL DEFAULT false,
    mfa_secret_enc TEXT,
    enabled BOOLEAN NOT NULL DEFAULT true,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS rw_sources (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    base_url TEXT NOT NULL,
    selectors JSONB NOT NULL DEFAULT '{}'::jsonb,
    state VARCHAR(20) NOT NULL DEFAULT 'NEW',
    last_checked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS rw_listings (
    id BIGSERIAL PRIMARY KEY,
    source_id BIGINT NOT NULL REFERENCES rw_sources(id) ON DELETE CASCADE,
    external_id VARCHAR(1000) NOT NULL,
    title VARCHAR(500) NOT NULL,
    city VARCHAR(180) NOT NULL DEFAULT '',
    address VARCHAR(300),
    property_type VARCHAR(60) NOT NULL DEFAULT '',
    offer_type VARCHAR(30) NOT NULL DEFAULT '',
    price NUMERIC(16,2),
    currency VARCHAR(8) NOT NULL DEFAULT 'CZK',
    area_m2 NUMERIC(10,2),
    rooms VARCHAR(60),
    description TEXT,
    url TEXT NOT NULL,
    image_url TEXT,
    payload JSONB NOT NULL DEFAULT '{}'::jsonb,
    fetched_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE(source_id, external_id)
);
CREATE INDEX IF NOT EXISTS rw_listings_city_idx ON rw_listings (lower(city));
CREATE INDEX IF NOT EXISTS rw_listings_price_idx ON rw_listings (price);
CREATE INDEX IF NOT EXISTS rw_listings_fetched_idx ON rw_listings (fetched_at DESC);

CREATE TABLE IF NOT EXISTS rw_download_job_definitions (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(160) NOT NULL,
    interval_minutes INTEGER NOT NULL CHECK (interval_minutes BETWEEN 15 AND 10080),
    source_ids JSONB NOT NULL DEFAULT '[]'::jsonb,
    active BOOLEAN NOT NULL DEFAULT true,
    next_run_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS rw_download_job_runs (
    id BIGSERIAL PRIMARY KEY,
    definition_id BIGINT REFERENCES rw_download_job_definitions(id) ON DELETE SET NULL,
    name VARCHAR(160) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'RUNNING',
    counts JSONB NOT NULL DEFAULT '{}'::jsonb,
    error TEXT,
    started_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    ended_at TIMESTAMPTZ
);
CREATE INDEX IF NOT EXISTS rw_download_runs_started_idx ON rw_download_job_runs (started_at DESC);

CREATE TABLE IF NOT EXISTS rw_user_job_definitions (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES rw_users(id) ON DELETE CASCADE,
    name VARCHAR(160) NOT NULL,
    recipient_email VARCHAR(254) NOT NULL,
    frequency VARCHAR(16) NOT NULL CHECK (frequency IN ('daily', 'weekly')),
    filters JSONB NOT NULL DEFAULT '{}'::jsonb,
    source_ids JSONB NOT NULL DEFAULT '[]'::jsonb,
    active BOOLEAN NOT NULL DEFAULT true,
    next_run_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS rw_user_job_runs (
    id BIGSERIAL PRIMARY KEY,
    definition_id BIGINT REFERENCES rw_user_job_definitions(id) ON DELETE SET NULL,
    user_id BIGINT NOT NULL REFERENCES rw_users(id) ON DELETE CASCADE,
    name VARCHAR(160) NOT NULL,
    recipient_email VARCHAR(254) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'RUNNING',
    filters JSONB NOT NULL DEFAULT '{}'::jsonb,
    counts JSONB NOT NULL DEFAULT '{}'::jsonb,
    error TEXT,
    started_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    ended_at TIMESTAMPTZ
);
CREATE INDEX IF NOT EXISTS rw_user_runs_started_idx ON rw_user_job_runs (started_at DESC);

INSERT INTO rw_schema_version(version) VALUES (1) ON CONFLICT (version) DO NOTHING;
