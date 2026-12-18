-- The whole schema for the first release. Until a version ships, change it here
-- (each feature adds its tables below). After that, every change is a new V<n> file.

-- Users and households
CREATE TABLE users (
    id              BIGSERIAL PRIMARY KEY,
    email           TEXT        NOT NULL,
    display_name    TEXT        NOT NULL,
    password_hash   TEXT        NOT NULL,
    current_household_id BIGINT,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX users_email_idx ON users (lower(email));

CREATE TABLE sessions (
    token_hash  TEXT PRIMARY KEY,
    user_id     BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at  TIMESTAMPTZ NOT NULL
);
CREATE INDEX sessions_user_idx ON sessions (user_id);

CREATE TABLE households (
    id          BIGSERIAL PRIMARY KEY,
    name        TEXT        NOT NULL,
    unit_system TEXT        NOT NULL DEFAULT 'metric',
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

ALTER TABLE users
    ADD CONSTRAINT users_current_household_fk
    FOREIGN KEY (current_household_id) REFERENCES households (id) ON DELETE SET NULL;

CREATE TABLE household_members (
    household_id BIGINT      NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    user_id      BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    role         TEXT        NOT NULL DEFAULT 'member',
    joined_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (household_id, user_id)
);

CREATE TABLE household_invites (
    code         TEXT PRIMARY KEY,
    household_id BIGINT      NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    created_by   BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at   TIMESTAMPTZ NOT NULL
);

-- Ingredients and aisles
-- Shop aisles, used to group shopping lists and ingredients.
CREATE TABLE categories (
    id           BIGSERIAL PRIMARY KEY,
    household_id BIGINT  NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    name         TEXT    NOT NULL,
    position     INT     NOT NULL DEFAULT 0
);
CREATE INDEX categories_household_idx ON categories (household_id);

-- The household's ingredient library. Recipes and shopping items point here.
CREATE TABLE ingredients (
    id           BIGSERIAL PRIMARY KEY,
    household_id BIGINT      NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    name         TEXT        NOT NULL,
    plural_name  TEXT,
    category_id  BIGINT      REFERENCES categories (id) ON DELETE SET NULL,
    default_unit TEXT,
    notes        TEXT,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ingredients_name_idx ON ingredients (household_id, lower(name));
