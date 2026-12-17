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
