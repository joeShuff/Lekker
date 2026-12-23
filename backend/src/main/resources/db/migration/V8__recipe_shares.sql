-- Public read-only links to recipes, one per recipe. Anyone with the token can read the recipe until the row goes.
-- The token is kept as it is, not hashed, so the household can copy the link again later.
CREATE TABLE recipe_shares (
    recipe_id  BIGINT      PRIMARY KEY REFERENCES recipes (id) ON DELETE CASCADE,
    token      TEXT        NOT NULL UNIQUE,
    created_by BIGINT      REFERENCES users (id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
