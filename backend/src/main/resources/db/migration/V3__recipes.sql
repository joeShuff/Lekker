-- Uploaded images. Files live in LEKKER_DATA_DIR/photos.
CREATE TABLE photos (
    id           BIGSERIAL PRIMARY KEY,
    household_id BIGINT      NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    file_name    TEXT        NOT NULL,
    content_type TEXT        NOT NULL,
    width        INT,
    height       INT,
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
