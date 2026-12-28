-- What happened in a household apart from its meals, list items and stock: recipes, lists, imports, people and settings.
CREATE TABLE household_events (
    id           BIGSERIAL PRIMARY KEY,
    household_id BIGINT      NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    kind         TEXT        NOT NULL,
    -- What it happened to, called what it was then: a recipe, a list, a person.
    name         TEXT        NOT NULL,
    user_id      BIGINT      REFERENCES users (id) ON DELETE SET NULL,
    at           TIMESTAMPTZ NOT NULL,
    details      JSONB       NOT NULL DEFAULT '{}'
);
CREATE INDEX household_events_household_idx ON household_events (household_id, at DESC);

-- Start with what's known. Imported recipes are left out, as a single import can bring in hundreds.
INSERT INTO household_events (household_id, kind, name, user_id, at)
SELECT r.household_id, 'recipe_added', r.name, r.created_by, r.created_at
FROM recipes r
WHERE NOT EXISTS (SELECT 1 FROM import_links l WHERE l.household_id = r.household_id AND l.kind = 'recipes' AND l.lekker_id = r.id)
ORDER BY r.id;

INSERT INTO household_events (household_id, kind, name, user_id, at)
SELECT m.household_id, 'member_joined', u.display_name, u.id, m.joined_at
FROM household_members m JOIN users u ON u.id = m.user_id
WHERE m.role <> 'owner'
ORDER BY m.joined_at;
