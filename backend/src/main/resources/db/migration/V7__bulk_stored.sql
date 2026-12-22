-- Ingredients the household keeps plenty of (flour, rice, oil), so recipes shouldn't put them straight on the list.
ALTER TABLE ingredients ADD COLUMN bulk_stored BOOLEAN NOT NULL DEFAULT false;

-- Set when a recipe adds a bulk stored ingredient: someone looks in the cupboard before it counts as something to buy.
ALTER TABLE shopping_items ADD COLUMN check_if_needed BOOLEAN NOT NULL DEFAULT false;
