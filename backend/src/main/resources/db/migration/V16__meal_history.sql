-- What happened to each planned meal: planned, changed, marked eaten or not, taken off the plan.
-- Kept for good like shopping_item_events: rows stay when their meal is deleted, so they carry its title.
CREATE TABLE meal_events (
    id             BIGSERIAL PRIMARY KEY,
    household_id   BIGINT      NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    -- The meal_plan row, which may be long gone. Ids aren't reused, so this still groups one meal's events.
    meal_id        BIGINT      NOT NULL,
    -- What the meal was called, and its recipe, at the time.
    title          TEXT        NOT NULL,
    recipe_id      BIGINT      REFERENCES recipes (id) ON DELETE SET NULL,
    kind           TEXT        NOT NULL CHECK (kind IN ('added', 'changed', 'eaten', 'uneaten', 'removed')),
    user_id        BIGINT      REFERENCES users (id) ON DELETE SET NULL,
    at             TIMESTAMPTZ NOT NULL,
    -- A meal that made way in a swap points at the event of the meal that was moved: they're undone together.
    swap_event_id  BIGINT      REFERENCES meal_events (id) ON DELETE CASCADE,
    details        JSONB       NOT NULL DEFAULT '{}'
);
CREATE INDEX meal_events_meal_idx ON meal_events (meal_id);
CREATE INDEX meal_events_household_idx ON meal_events (household_id, at DESC);
CREATE INDEX meal_events_swap_idx ON meal_events (swap_event_id);

-- Start with what's known. Imported meals are left out, as a single import can bring in hundreds.
-- The day isn't given, as a meal may have moved since it was planned.
INSERT INTO meal_events (household_id, meal_id, title, recipe_id, kind, user_id, at)
SELECT m.household_id, m.id, m.title, m.recipe_id, 'added', m.created_by, m.created_at
FROM meal_plan m
WHERE NOT EXISTS (SELECT 1 FROM import_links l WHERE l.household_id = m.household_id AND l.kind = 'meals' AND l.lekker_id = m.id)
ORDER BY m.id;
