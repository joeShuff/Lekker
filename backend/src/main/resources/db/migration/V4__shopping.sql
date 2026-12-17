CREATE TABLE shops (
    id           BIGSERIAL PRIMARY KEY,
    household_id BIGINT      NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    name         TEXT        NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE shopping_lists (
    id           BIGSERIAL PRIMARY KEY,
    household_id BIGINT      NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    name         TEXT        NOT NULL,
    shop_id      BIGINT      REFERENCES shops (id) ON DELETE SET NULL,
    position     INT         NOT NULL DEFAULT 0,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE shopping_items (
    id            BIGSERIAL PRIMARY KEY,
    list_id       BIGINT      NOT NULL REFERENCES shopping_lists (id) ON DELETE CASCADE,
    household_id  BIGINT      NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    name          TEXT        NOT NULL,
    ingredient_id BIGINT      REFERENCES ingredients (id) ON DELETE SET NULL,
    amount        DOUBLE PRECISION,
    unit          TEXT,
    note          TEXT,
    priority      TEXT        NOT NULL DEFAULT 'normal' CHECK (priority IN ('normal', 'urgent', 'optional')),
    category_id   BIGINT      REFERENCES categories (id) ON DELETE SET NULL,
    recipe_id     BIGINT      REFERENCES recipes (id) ON DELETE SET NULL,
    added_by      BIGINT      REFERENCES users (id) ON DELETE SET NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    checked_at    TIMESTAMPTZ,
    checked_by    BIGINT      REFERENCES users (id) ON DELETE SET NULL
);
CREATE INDEX shopping_items_list_idx ON shopping_items (list_id, checked_at);
CREATE INDEX shopping_items_name_idx ON shopping_items (household_id, lower(name));

CREATE TABLE shopping_item_tags (
    item_id BIGINT NOT NULL REFERENCES shopping_items (id) ON DELETE CASCADE,
    tag     TEXT   NOT NULL,
    PRIMARY KEY (item_id, tag)
);

-- Every tick in a shop, used to learn the order you walk round it.
CREATE TABLE shop_checkoffs (
    id           BIGSERIAL PRIMARY KEY,
    household_id BIGINT      NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    shop_id      BIGINT      NOT NULL REFERENCES shops (id) ON DELETE CASCADE,
    item_key     TEXT        NOT NULL,
    category_id  BIGINT,
    checked_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX shop_checkoffs_shop_idx ON shop_checkoffs (shop_id, checked_at DESC);

-- What the household has put on lists before, kept after items are cleared:
-- feeds suggestions and remembers which aisle free-text items go in.
CREATE TABLE item_memory (
    household_id BIGINT      NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    name_key     TEXT        NOT NULL,
    name         TEXT        NOT NULL,
    category_id  BIGINT      REFERENCES categories (id) ON DELETE SET NULL,
    uses         INT         NOT NULL DEFAULT 0,
    last_used    TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (household_id, name_key)
);
