-- Public read-only links to recipes, one per recipe. Anyone with the token can read the recipe until the row goes.
-- The token is kept as it is, not hashed, so the household can copy the link again later.
CREATE TABLE recipe_shares (
    recipe_id     BIGINT      PRIMARY KEY REFERENCES recipes (id) ON DELETE CASCADE,
    token         TEXT        NOT NULL UNIQUE,
    -- Set when the link needs a password. Whoever gets it right is given access_key as a cookie,
    -- and each new password comes with a new key, so the old one stops working.
    password_hash TEXT,
    access_key    TEXT,
    show_notes    BOOLEAN     NOT NULL DEFAULT true,
    -- What the household said about the recipe each time they ate it.
    show_comments BOOLEAN     NOT NULL DEFAULT false,
    -- Whether visitors can download the recipe as a PDF.
    allow_pdf     BOOLEAN     NOT NULL DEFAULT true,
    created_by    BIGINT      REFERENCES users (id) ON DELETE SET NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK ((password_hash IS NULL) = (access_key IS NULL))
);
