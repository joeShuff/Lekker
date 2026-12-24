-- A menu is a set of recipes that are cooked together, such as Christmas dinner. It points at the
-- recipes, which stay recipes of their own.
CREATE TABLE menus (
    id           BIGSERIAL PRIMARY KEY,
    household_id BIGINT      NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    name         TEXT        NOT NULL,
    -- How many people it feeds. Each dish has servings of its own, scaled with this.
    people       INT         NOT NULL CHECK (people > 0),
    created_by   BIGINT      REFERENCES users (id) ON DELETE SET NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX menus_household_idx ON menus (household_id);

CREATE TABLE menu_dishes (
    menu_id   BIGINT NOT NULL REFERENCES menus (id) ON DELETE CASCADE,
    recipe_id BIGINT NOT NULL REFERENCES recipes (id) ON DELETE CASCADE,
    servings  INT    NOT NULL CHECK (servings > 0),
    position  INT    NOT NULL,
    PRIMARY KEY (menu_id, recipe_id)
);
CREATE INDEX menu_dishes_recipe_idx ON menu_dishes (recipe_id);

-- A menu on the plan. Its dishes are ordinary meals that point here. The name is kept, so the plan
-- still reads the same after the menu is renamed or deleted.
CREATE TABLE planned_menus (
    id           BIGSERIAL PRIMARY KEY,
    household_id BIGINT NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    menu_id      BIGINT REFERENCES menus (id) ON DELETE SET NULL,
    name         TEXT   NOT NULL,
    people       INT    NOT NULL CHECK (people > 0)
);
CREATE INDEX planned_menus_household_idx ON planned_menus (household_id);

ALTER TABLE meal_plan
    ADD COLUMN planned_menu_id BIGINT REFERENCES planned_menus (id) ON DELETE SET NULL;
CREATE INDEX meal_plan_planned_menu_idx ON meal_plan (planned_menu_id);
