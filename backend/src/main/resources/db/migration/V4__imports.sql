-- Imports run in the background, one per household at a time. A run keeps its progress and
-- report, so the Import page can show it live and again later. Passwords and API keys given to
-- an import are never stored: settings only keeps the plain values.
CREATE TABLE import_runs (
    id           BIGSERIAL PRIMARY KEY,
    household_id BIGINT      NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    provider     TEXT        NOT NULL,
    action       TEXT        NOT NULL,
    -- running, previewed (waiting for the user to choose what to import), done or failed
    status       TEXT        NOT NULL,
    preview      BOOLEAN     NOT NULL DEFAULT false,
    settings     TEXT        NOT NULL DEFAULT '{}',
    progress     TEXT,
    report       TEXT,
    error        TEXT,
    started_by   BIGINT      REFERENCES users (id) ON DELETE SET NULL,
    started_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    finished_at  TIMESTAMPTZ
);
CREATE INDEX import_runs_household_idx ON import_runs (household_id, started_at DESC);

-- What each imported thing was called in its source, so running an import again skips it and
-- an imported meal can find its imported recipe. lekker_id is a recipe or meal id, by kind; a
-- link whose recipe or meal has since been deleted is ignored and replaced.
CREATE TABLE import_links (
    household_id BIGINT NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    provider     TEXT   NOT NULL,
    kind         TEXT   NOT NULL CHECK (kind IN ('recipes', 'meals')),
    external_id  TEXT   NOT NULL,
    lekker_id    BIGINT NOT NULL,
    PRIMARY KEY (household_id, provider, kind, external_id)
);
