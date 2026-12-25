-- An invite lets one person in, or any number until it expires. Older ones count as being for one.
ALTER TABLE household_invites ADD COLUMN single_use BOOLEAN NOT NULL DEFAULT TRUE;

-- Who joined with which invite, kept as a record.
CREATE TABLE household_invite_uses (
    id      BIGSERIAL PRIMARY KEY,
    code    TEXT        NOT NULL REFERENCES household_invites (code) ON DELETE CASCADE,
    user_id BIGINT      REFERENCES users (id) ON DELETE SET NULL,
    used_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX household_invite_uses_code_idx ON household_invite_uses (code);
