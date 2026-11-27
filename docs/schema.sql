-- SyriaJobs Finder — PostgreSQL schema for a hosted backend (optional next phase).
-- Mirrors the JSON feed contract in docs/ARCHITECTURE.md so the Android app is unchanged.

CREATE EXTENSION IF NOT EXISTS vector;     -- pgvector, for semantic search
CREATE EXTENSION IF NOT EXISTS pg_trgm;    -- fuzzy text search

CREATE TABLE organizations (
    id          BIGSERIAL PRIMARY KEY,
    name        TEXT NOT NULL UNIQUE,
    org_type    TEXT NOT NULL DEFAULT 'other'
                CHECK (org_type IN ('un','ingo','local_ngo','government','private','intl_org','agency','other')),
    website     TEXT,
    verified    BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE TABLE sources (
    id               TEXT PRIMARY KEY,                -- e.g. reliefweb, tg_syrjob
    name             TEXT NOT NULL,
    type             TEXT NOT NULL CHECK (type IN ('reliefweb','telegram','rss','html','facebook','linkedin')),
    config           JSONB NOT NULL DEFAULT '{}',     -- channel, url, selectors…
    reliability      TEXT NOT NULL DEFAULT 'unverified'
                     CHECK (reliability IN ('official','verified_channel','public_page','unverified')),
    enabled          BOOLEAN NOT NULL DEFAULT TRUE,
    interval_minutes INT NOT NULL DEFAULT 30,
    store_full_text  BOOLEAN NOT NULL DEFAULT TRUE,
    state            JSONB NOT NULL DEFAULT '{}',     -- last post id, seen urls
    last_run         TIMESTAMPTZ,
    last_ok          TIMESTAMPTZ,
    consecutive_fails INT NOT NULL DEFAULT 0
);

CREATE TABLE source_posts (                            -- raw items as collected
    id           BIGSERIAL PRIMARY KEY,
    source_id    TEXT NOT NULL REFERENCES sources(id) ON DELETE CASCADE,
    native_id    TEXT NOT NULL,
    url          TEXT NOT NULL,
    raw_text     TEXT,
    published_at TIMESTAMPTZ,
    collected_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    forwarded_from TEXT,
    UNIQUE (source_id, native_id)
);

CREATE TABLE locations (
    id        TEXT PRIMARY KEY,                       -- damascus, aleppo, turkey…
    name_en   TEXT NOT NULL,
    name_ar   TEXT NOT NULL,
    kind      TEXT NOT NULL CHECK (kind IN ('governorate','country'))
);

CREATE TABLE categories (
    id      TEXT PRIMARY KEY,                         -- it, finance, meal…
    name_en TEXT NOT NULL,
    name_ar TEXT NOT NULL,
    keywords TEXT[] NOT NULL DEFAULT '{}'
);

CREATE TABLE jobs (
    id              TEXT PRIMARY KEY,                 -- sha1(source|native_id)[:14]
    source_post_id  BIGINT REFERENCES source_posts(id) ON DELETE SET NULL,
    source_id       TEXT NOT NULL REFERENCES sources(id),
    organization_id BIGINT REFERENCES organizations(id),
    title           TEXT NOT NULL,
    location_text   TEXT,
    governorate_id  TEXT REFERENCES locations(id),
    city            TEXT,
    country_id      TEXT REFERENCES locations(id),
    scope           TEXT CHECK (scope IN ('syria','neighboring','international','remote')),
    work_mode       TEXT CHECK (work_mode IN ('onsite','remote','hybrid')),
    employment_type TEXT CHECK (employment_type IN ('full_time','part_time','temporary','contract','consultancy','internship','volunteer')),
    experience_level TEXT CHECK (experience_level IN ('none','fresh','0-1','1-3','3-5','5-10','10+')),
    experience_years INT,
    languages       TEXT[] NOT NULL DEFAULT '{}',
    salary          TEXT,
    description     TEXT,
    responsibilities TEXT,
    qualifications  TEXT,
    education       TEXT,
    how_to_apply    TEXT,
    url             TEXT NOT NULL,
    apply_url       TEXT,
    published_at    TIMESTAMPTZ,
    first_seen_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    deadline        DATE,
    status          TEXT NOT NULL DEFAULT 'active',
    ai_extracted    BOOLEAN NOT NULL DEFAULT FALSE,
    hidden          BOOLEAN NOT NULL DEFAULT FALSE,
    duplicate_of    TEXT REFERENCES jobs(id),
    search_text     TEXT,                             -- normalized AR/EN text
    embedding       vector(768)
);
CREATE INDEX jobs_deadline_idx ON jobs (deadline);
CREATE INDEX jobs_first_seen_idx ON jobs (first_seen_at DESC);
CREATE INDEX jobs_search_trgm ON jobs USING gin (search_text gin_trgm_ops);
CREATE INDEX jobs_embedding_idx ON jobs USING hnsw (embedding vector_cosine_ops);

CREATE TABLE job_specializations (
    job_id      TEXT REFERENCES jobs(id) ON DELETE CASCADE,
    category_id TEXT REFERENCES categories(id),
    PRIMARY KEY (job_id, category_id)
);

CREATE TABLE job_skills (
    job_id TEXT REFERENCES jobs(id) ON DELETE CASCADE,
    skill  TEXT NOT NULL,
    PRIMARY KEY (job_id, skill)
);

CREATE TABLE job_attachments (
    id        BIGSERIAL PRIMARY KEY,
    job_id    TEXT REFERENCES jobs(id) ON DELETE CASCADE,
    kind      TEXT CHECK (kind IN ('pdf','image','other')),
    url       TEXT NOT NULL,
    extracted_text TEXT
);

CREATE TABLE job_duplicates (
    job_id       TEXT REFERENCES jobs(id) ON DELETE CASCADE,
    other_job_id TEXT REFERENCES jobs(id) ON DELETE CASCADE,
    confidence   TEXT NOT NULL CHECK (confidence IN ('same','maybe')),
    reviewed     BOOLEAN NOT NULL DEFAULT FALSE,
    decision     TEXT CHECK (decision IN ('same','different')),
    PRIMARY KEY (job_id, other_job_id)
);

CREATE TABLE collection_logs (
    id         BIGSERIAL PRIMARY KEY,
    source_id  TEXT REFERENCES sources(id) ON DELETE CASCADE,
    started_at TIMESTAMPTZ NOT NULL,
    seconds    REAL,
    ok         BOOLEAN NOT NULL,
    new_count  INT, updated_count INT, skipped_count INT,
    error      TEXT
);

CREATE TABLE user_reports (                            -- anonymous; no user table exists
    id         BIGSERIAL PRIMARY KEY,
    job_id     TEXT REFERENCES jobs(id) ON DELETE SET NULL,
    reason     TEXT NOT NULL CHECK (reason IN ('expired','incorrect','broken_link','suspicious','duplicate','other')),
    comment    TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    resolved   BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE TABLE notification_topics (                     -- topic catalogue only; subscriptions stay on devices
    id       TEXT PRIMARY KEY,                         -- cat:meal, org:un, gov:damascus, remote
    name_en  TEXT NOT NULL,
    name_ar  TEXT NOT NULL
);

CREATE TABLE application_settings (
    key   TEXT PRIMARY KEY,
    value JSONB NOT NULL
);

-- Operators of the admin API (not app users).
CREATE TABLE admin_users (
    id            BIGSERIAL PRIMARY KEY,
    email         TEXT NOT NULL UNIQUE,
    password_hash TEXT NOT NULL,
    role          TEXT NOT NULL CHECK (role IN ('owner','editor','viewer'))
);
