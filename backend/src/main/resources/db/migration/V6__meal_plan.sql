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
