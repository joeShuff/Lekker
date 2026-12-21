-- Changes made on a phone without signal are sent later, and sent again when no answer came back.
-- Each has an id made on the phone. It's kept here with the answer, so a repeat gets the same
-- answer instead of being applied twice. (V5 belongs to the purchases change.)
CREATE TABLE applied_changes (
    user_id    BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    change_id  TEXT        NOT NULL,
    started_at TIMESTAMPTZ NOT NULL,
    -- The answer. No status yet means it's still being applied.
    status     INT,
    body       TEXT,
    PRIMARY KEY (user_id, change_id)
);
