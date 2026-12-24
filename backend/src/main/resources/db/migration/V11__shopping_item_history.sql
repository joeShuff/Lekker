-- What happened to each item on a shopping list: added, added to, changed, ticked off, put back, removed.
-- Kept for good, so it can be analysed: rows stay when their item is deleted, which is why they carry its name and ingredient.
CREATE TABLE shopping_item_events (
    id            BIGSERIAL PRIMARY KEY,
    household_id  BIGINT      NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    -- The shopping_items row, which may be long gone. Ids aren't reused, so this still groups one item's events.
    item_id       BIGINT      NOT NULL,
    -- What the item was called, and its ingredient, at the time.
    name          TEXT        NOT NULL,
    ingredient_id BIGINT      REFERENCES ingredients (id) ON DELETE SET NULL,
    kind          TEXT        NOT NULL CHECK (kind IN ('added', 'added_more', 'changed', 'ticked', 'unticked', 'removed')),
    user_id       BIGINT      REFERENCES users (id) ON DELETE SET NULL,
    at            TIMESTAMPTZ NOT NULL,
    -- Names of recipes, shops and so on as they were then, so renaming or deleting one doesn't rewrite history.
    details       JSONB       NOT NULL DEFAULT '{}'
);
CREATE INDEX shopping_item_events_item_idx ON shopping_item_events (item_id);
CREATE INDEX shopping_item_events_household_idx ON shopping_item_events (household_id, at DESC);

-- Start with what's known about the items already on lists. Their amounts are left out, as they may have been added to since.
INSERT INTO shopping_item_events (household_id, item_id, name, ingredient_id, kind, user_id, at, details)
SELECT i.household_id, i.id, i.name, i.ingredient_id, 'added', i.added_by, i.created_at,
       CASE WHEN r.id IS NULL THEN '{}'::jsonb
            ELSE jsonb_build_object('wantedFor', jsonb_build_array(jsonb_build_object('name', r.name))) END
FROM shopping_items i
LEFT JOIN recipes r ON r.id = i.recipe_id;

INSERT INTO shopping_item_events (household_id, item_id, name, ingredient_id, kind, user_id, at, details)
SELECT i.household_id, i.id, i.name, i.ingredient_id, 'ticked', i.checked_by, i.checked_at,
       jsonb_strip_nulls(jsonb_build_object('shopName', (
           SELECT s.name FROM purchases p JOIN shops s ON s.id = p.shop_id
           WHERE p.item_id = i.id AND p.bought_at = i.checked_at LIMIT 1
       )))
FROM shopping_items i
WHERE i.checked_at IS NOT NULL;
