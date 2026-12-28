-- Backups of one household's data. The files live in LEKKER_DATA_DIR/backups.
CREATE TABLE household_backups (
    id           BIGSERIAL PRIMARY KEY,
    household_id BIGINT      NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    file_name    TEXT        NOT NULL,
    size_bytes   BIGINT      NOT NULL,
    -- Made on schedule, rather than because someone asked.
    automatic    BOOLEAN     NOT NULL,
    made_by      BIGINT      REFERENCES users (id) ON DELETE SET NULL,
    made_at      TIMESTAMPTZ NOT NULL,
    recipes      INT         NOT NULL,
    meals        INT         NOT NULL,
    photos       INT         NOT NULL
);
CREATE INDEX household_backups_household_idx ON household_backups (household_id, made_at DESC);

ALTER TABLE households
    ADD COLUMN backup_every TEXT NOT NULL DEFAULT 'daily' CHECK (backup_every IN ('off', 'daily', 'weekly')),
    -- How many of the automatic ones to keep.
    ADD COLUMN backup_keep INT NOT NULL DEFAULT 7 CHECK (backup_keep BETWEEN 1 AND 30),
    -- When the last automatic backup went wrong. Cleared by the next good one.
    ADD COLUMN backup_failed_at TIMESTAMPTZ;
