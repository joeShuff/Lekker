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
