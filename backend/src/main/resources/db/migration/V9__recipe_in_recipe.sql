-- An ingredient you can make from another recipe, such as a curry's roux, and how many servings of that recipe it takes.
-- Deleting the other recipe leaves a plain ingredient.
ALTER TABLE recipe_ingredients
    ADD COLUMN made_from_recipe_id BIGINT REFERENCES recipes (id) ON DELETE SET NULL,
    ADD COLUMN made_from_servings  DOUBLE PRECISION;
CREATE INDEX recipe_ingredients_made_from_idx ON recipe_ingredients (made_from_recipe_id);
