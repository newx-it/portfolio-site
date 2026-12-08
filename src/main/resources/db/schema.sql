-- idempotent: safe to run on every startup
-- postgres 13+ required

CREATE EXTENSION IF NOT EXISTS citext;  -- email, case insensitive

--
-- users
--
CREATE TABLE IF NOT EXISTS users (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    email         citext NOT NULL UNIQUE,
    display_name  text,
    is_admin      boolean NOT NULL DEFAULT false,
    created_at    timestamptz NOT NULL DEFAULT now(),
    last_login_at timestamptz,
    CONSTRAINT users_email_format CHECK (email ~ '^[^@\s]+@[^@\s]+\.[^@\s]+$')
);

--
-- magic links
-- only a SHA-256 hash of the token is stored
-- the raw token only exists in the emailed URL
-- single use 
-- expires after 15 minutes
--
CREATE TABLE IF NOT EXISTS magic_links (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    email        citext NOT NULL,                 -- user row is created on first successful login
    token_hash   bytea  NOT NULL UNIQUE,
    created_at   timestamptz NOT NULL DEFAULT now(),
    expires_at   timestamptz NOT NULL DEFAULT now() + interval '15 minutes',
    consumed_at  timestamptz,
    requested_ip text,
    CONSTRAINT magic_links_expiry_after_create CHECK (expires_at > created_at)
);
CREATE INDEX IF NOT EXISTS magic_links_email_created_idx ON magic_links (email, created_at DESC);
CREATE INDEX IF NOT EXISTS magic_links_ip_created_idx    ON magic_links (requested_ip, created_at DESC);
CREATE INDEX IF NOT EXISTS magic_links_expires_idx       ON magic_links (expires_at);

--
-- Sessions 
-- created once a magic link is consumed
-- cookie holds the raw token
--
CREATE TABLE IF NOT EXISTS sessions (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id      uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash   bytea NOT NULL UNIQUE,
    created_at   timestamptz NOT NULL DEFAULT now(),
    last_seen_at timestamptz NOT NULL DEFAULT now(),
    expires_at   timestamptz NOT NULL DEFAULT now() + interval '30 days',
    user_agent   text,
    ip           text
);
CREATE INDEX IF NOT EXISTS sessions_user_idx    ON sessions (user_id);
CREATE INDEX IF NOT EXISTS sessions_expires_idx ON sessions (expires_at);

--
-- projects
--
CREATE TABLE IF NOT EXISTS projects (
    id               bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    slug             text NOT NULL UNIQUE CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$'),  -- anchor: #p-<slug>
    title            text NOT NULL,
    folder           text NOT NULL CHECK (folder ~ '^[A-Za-z0-9._-]+$'),              -- /videos/<folder>/frame_0001.png
    frame_count      integer NOT NULL DEFAULT 80 CHECK (frame_count BETWEEN 1 AND 2000),
    description_html text NOT NULL DEFAULT '',                                        -- admin-authored, trusted HTML
    sort_order       integer NOT NULL DEFAULT 0,
    is_published     boolean NOT NULL DEFAULT true,
    like_count       integer NOT NULL DEFAULT 0 CHECK (like_count >= 0),              -- maintained by trigger
    created_by       uuid REFERENCES users(id) ON DELETE SET NULL,
    created_at       timestamptz NOT NULL DEFAULT now(),
    updated_at       timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS projects_order_idx ON projects (is_published, sort_order, id);

CREATE TABLE IF NOT EXISTS project_links (
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id bigint NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    label      text NOT NULL,
    href       text NOT NULL CHECK (href ~* '^https?://'),
    position   integer NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS project_links_project_idx ON project_links (project_id, position);

-- 
-- likes
-- one per (user, project) pair
-- enforced by the primary key
-- 
CREATE TABLE IF NOT EXISTS likes (
    user_id    uuid   NOT NULL REFERENCES users(id)    ON DELETE CASCADE,
    project_id bigint NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, project_id)
);
CREATE INDEX IF NOT EXISTS likes_project_idx ON likes (project_id);

-- 
-- triggers
-- 

-- stamps row with date+time when updated
CREATE OR REPLACE FUNCTION set_updated_at() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    NEW.updated_at := now();
    RETURN NEW;
END $$;

-- uses trigger on projects
DROP TRIGGER IF EXISTS projects_set_updated_at ON projects;
CREATE TRIGGER projects_set_updated_at
    BEFORE UPDATE ON projects
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- handles adding/removing likes
CREATE OR REPLACE FUNCTION sync_like_count() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        UPDATE projects SET like_count = like_count + 1 WHERE id = NEW.project_id;
    ELSIF TG_OP = 'DELETE' THEN
        UPDATE projects SET like_count = GREATEST(like_count - 1, 0) WHERE id = OLD.project_id;
    END IF;
    RETURN NULL;
END $$;

-- uses trigger on likes
DROP TRIGGER IF EXISTS likes_sync_count ON likes;
CREATE TRIGGER likes_sync_count
    AFTER INSERT OR DELETE ON likes
    FOR EACH ROW EXECUTE FUNCTION sync_like_count();

--
-- housekeeping
-- deletes old expired links and sessions
--
CREATE OR REPLACE FUNCTION purge_expired_auth() RETURNS void LANGUAGE sql AS $$
    DELETE FROM magic_links WHERE expires_at < now() - interval '1 day';
    DELETE FROM sessions    WHERE expires_at < now();
$$;
