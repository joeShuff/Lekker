-- Suggestions put what's bought lately first: each time something goes on a list its score
-- goes up by 1, and the score halves every 30 days. Start from the old all-time count, aged
-- by how long ago each item was last added.
ALTER TABLE item_memory ADD COLUMN score DOUBLE PRECISION NOT NULL DEFAULT 0;
UPDATE item_memory
SET score = uses * power(0.5, extract(epoch FROM now() - last_used) / (30 * 86400));

-- The notes and tags an item has been added with, offered as suggestions of their own
-- ("Tomatoes · on the vine"). Only the few most recent per item are kept.
CREATE TABLE item_memory_variants (
    id           BIGSERIAL PRIMARY KEY,
    household_id BIGINT      NOT NULL,
    name_key     TEXT        NOT NULL,
    note         TEXT,
    tags         TEXT[]      NOT NULL DEFAULT '{}',
    last_used    TIMESTAMPTZ NOT NULL,
    FOREIGN KEY (household_id, name_key) REFERENCES item_memory (household_id, name_key) ON DELETE CASCADE
);
CREATE INDEX item_memory_variants_item_idx ON item_memory_variants (household_id, name_key);

-- Seed them from what's on the lists now: the latest three different note-and-tags
-- combinations for each remembered name.
WITH extras AS (
    SELECT i.household_id,
           m.name_key,
           i.note,
           coalesce((SELECT array_agg(t.tag ORDER BY t.tag) FROM shopping_item_tags t WHERE t.item_id = i.id), '{}') AS tags,
           i.updated_at
    FROM shopping_items i
    JOIN item_memory m ON m.household_id = i.household_id AND m.name_key = lower(trim(i.name))
),
latest AS (
    SELECT household_id, name_key, note, tags, max(updated_at) AS last_used
    FROM extras
    WHERE note IS NOT NULL OR cardinality(tags) > 0
    GROUP BY household_id, name_key, note, tags
),
ranked AS (
    SELECT *, row_number() OVER (PARTITION BY household_id, name_key ORDER BY last_used DESC) AS n
    FROM latest
)
INSERT INTO item_memory_variants (household_id, name_key, note, tags, last_used)
SELECT household_id, name_key, note, tags, last_used FROM ranked WHERE n <= 3;
