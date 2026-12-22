-- What was bought: a row for each item ticked off, kept after the item itself is cleared.
CREATE TABLE purchases (
    id            BIGSERIAL PRIMARY KEY,
    household_id  BIGINT      NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    -- The list item that was ticked, so unticking it can take the purchase back.
    item_id       BIGINT      REFERENCES shopping_items (id) ON DELETE SET NULL,
    name          TEXT        NOT NULL,
    ingredient_id BIGINT      REFERENCES ingredients (id) ON DELETE SET NULL,
    amount        DOUBLE PRECISION,
    unit          TEXT,
    note          TEXT,
    shop_id       BIGINT      REFERENCES shops (id) ON DELETE SET NULL,
    bought_by     BIGINT      REFERENCES users (id) ON DELETE SET NULL,
    bought_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX purchases_household_idx ON purchases (household_id, bought_at DESC);
CREATE INDEX purchases_item_idx ON purchases (item_id);

-- Start with the ticked items that haven't been cleared yet. Only ones whose tick was also
-- logged in a shop count (matched by time, as merging ingredients changes the logged key): ticks with no shop record may just be someone tidying the list.
INSERT INTO purchases (household_id, item_id, name, ingredient_id, amount, unit, note, shop_id, bought_by, bought_at)
SELECT DISTINCT ON (i.id)
       i.household_id, i.id, i.name, i.ingredient_id, i.amount, i.unit, i.note, c.shop_id, i.checked_by, i.checked_at
FROM shopping_items i
JOIN shop_checkoffs c
  ON c.household_id = i.household_id
 AND c.checked_at BETWEEN i.checked_at - interval '1 second' AND i.checked_at + interval '1 second'
WHERE i.checked_at IS NOT NULL
ORDER BY i.id, abs(extract(epoch FROM c.checked_at - i.checked_at));
