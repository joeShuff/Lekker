-- What happened when a planned meal was eaten: the plan doubles as each recipe's history.
-- A meal counts as eaten once it's marked done or its day has passed.
ALTER TABLE meal_plan
    ADD COLUMN comment        TEXT,
    -- Portions (or an amount in leftovers_unit) put away after cooking it.
    ADD COLUMN leftovers      DOUBLE PRECISION,
    ADD COLUMN leftovers_unit TEXT;

CREATE INDEX meal_plan_recipe_idx ON meal_plan (household_id, recipe_id, date);

CREATE TABLE meal_photos (
    meal_id  BIGINT NOT NULL REFERENCES meal_plan (id) ON DELETE CASCADE,
    photo_id BIGINT NOT NULL REFERENCES photos (id) ON DELETE CASCADE,
    position INT    NOT NULL,
    PRIMARY KEY (meal_id, photo_id)
);
