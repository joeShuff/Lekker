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

-- Recipes and photos
-- Uploaded images. Files live in LEKKER_DATA_DIR/photos.
CREATE TABLE photos (
    id           BIGSERIAL PRIMARY KEY,
    household_id BIGINT      NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    file_name    TEXT        NOT NULL,
    content_type TEXT        NOT NULL,
    width        INT,
    height       INT,
    uploaded_by  BIGINT      REFERENCES users (id) ON DELETE SET NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE recipes (
    id            BIGSERIAL PRIMARY KEY,
    household_id  BIGINT      NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    name          TEXT        NOT NULL,
    description   TEXT,
    servings      INT         NOT NULL DEFAULT 4,
    prep_minutes  INT,
    cook_minutes  INT,
    source_url    TEXT,
    notes         TEXT,
    created_by    BIGINT      REFERENCES users (id) ON DELETE SET NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX recipes_household_idx ON recipes (household_id);

CREATE TABLE recipe_tags (
    recipe_id BIGINT NOT NULL REFERENCES recipes (id) ON DELETE CASCADE,
    tag       TEXT   NOT NULL,
    PRIMARY KEY (recipe_id, tag)
);

CREATE TABLE recipe_photos (
    recipe_id BIGINT NOT NULL REFERENCES recipes (id) ON DELETE CASCADE,
    photo_id  BIGINT NOT NULL REFERENCES photos (id) ON DELETE CASCADE,
    position  INT    NOT NULL,
    PRIMARY KEY (recipe_id, photo_id)
);

CREATE TABLE recipe_steps (
    id        BIGSERIAL PRIMARY KEY,
    recipe_id BIGINT NOT NULL REFERENCES recipes (id) ON DELETE CASCADE,
    position  INT    NOT NULL,
    text      TEXT   NOT NULL,
    minutes   INT,
    photo_id  BIGINT REFERENCES photos (id) ON DELETE SET NULL
);
CREATE INDEX recipe_steps_recipe_idx ON recipe_steps (recipe_id);

CREATE TABLE recipe_ingredients (
    id            BIGSERIAL PRIMARY KEY,
    recipe_id     BIGINT  NOT NULL REFERENCES recipes (id) ON DELETE CASCADE,
    position      INT     NOT NULL,
    ingredient_id BIGINT  NOT NULL REFERENCES ingredients (id) ON DELETE RESTRICT,
    amount        DOUBLE PRECISION,
    unit          TEXT,
    note          TEXT,
    section       TEXT,
    optional      BOOLEAN NOT NULL DEFAULT false
);
CREATE INDEX recipe_ingredients_recipe_idx ON recipe_ingredients (recipe_id);
CREATE INDEX recipe_ingredients_ingredient_idx ON recipe_ingredients (ingredient_id);

-- Shops and shopping lists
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

-- Storage and stock
-- Freezer, fridge, cupboard...
CREATE TABLE storage_locations (
    id           BIGSERIAL PRIMARY KEY,
    household_id BIGINT NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    name         TEXT   NOT NULL,
    kind         TEXT   NOT NULL DEFAULT 'other' CHECK (kind IN ('freezer', 'fridge', 'cupboard', 'other')),
    position     INT    NOT NULL DEFAULT 0
);

-- One batch of something in storage, e.g. "Bolognese, 2 portions, frozen 3 Dec".
CREATE TABLE stock_items (
    id            BIGSERIAL PRIMARY KEY,
    household_id  BIGINT           NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    location_id   BIGINT           NOT NULL REFERENCES storage_locations (id) ON DELETE CASCADE,
    name          TEXT             NOT NULL,
    recipe_id     BIGINT           REFERENCES recipes (id) ON DELETE SET NULL,
    ingredient_id BIGINT           REFERENCES ingredients (id) ON DELETE SET NULL,
    quantity      DOUBLE PRECISION NOT NULL,
    unit          TEXT,
    note          TEXT,
    added_at      TIMESTAMPTZ      NOT NULL DEFAULT now(),
    added_by      BIGINT           REFERENCES users (id) ON DELETE SET NULL,
    updated_at    TIMESTAMPTZ      NOT NULL DEFAULT now()
);
CREATE INDEX stock_items_location_idx ON stock_items (location_id);

-- What went in and came out, for the history view.
CREATE TABLE stock_events (
    id            BIGSERIAL PRIMARY KEY,
    household_id  BIGINT           NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    stock_item_id BIGINT           REFERENCES stock_items (id) ON DELETE SET NULL,
    name          TEXT             NOT NULL,
    location_name TEXT             NOT NULL,
    kind          TEXT             NOT NULL,
    quantity      DOUBLE PRECISION NOT NULL,
    unit          TEXT,
    at            TIMESTAMPTZ      NOT NULL DEFAULT now(),
    user_id       BIGINT           REFERENCES users (id) ON DELETE SET NULL
);
CREATE INDEX stock_events_household_idx ON stock_events (household_id, at DESC);

-- Meal plan
CREATE TABLE meal_plan (
    id            BIGSERIAL PRIMARY KEY,
    household_id  BIGINT      NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    date          DATE        NOT NULL,
    slot          TEXT        NOT NULL DEFAULT 'dinner' CHECK (slot IN ('breakfast', 'lunch', 'dinner', 'snack')),
    title         TEXT        NOT NULL,
    recipe_id     BIGINT      REFERENCES recipes (id) ON DELETE SET NULL,
    -- No foreign key: once the batch is used up the meal must still know it came from the freezer.
    stock_item_id BIGINT,
    servings      INT,
    note          TEXT,
    done          BOOLEAN     NOT NULL DEFAULT false,
    created_by    BIGINT      REFERENCES users (id) ON DELETE SET NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX meal_plan_household_date_idx ON meal_plan (household_id, date);

-- API keys for assistants
-- Personal access tokens, used by the MCP server (and anything else that can't hold a cookie).
CREATE TABLE api_tokens (
    id           BIGSERIAL PRIMARY KEY,
    user_id      BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    household_id BIGINT      NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    name         TEXT        NOT NULL,
    token_hash   TEXT        NOT NULL UNIQUE,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_used_at TIMESTAMPTZ
);
CREATE INDEX api_tokens_user_idx ON api_tokens (user_id);
