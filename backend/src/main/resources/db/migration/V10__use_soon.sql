-- "Use soon": shopping that's probably getting old, guessed from when it was bought.

-- Set when someone says it's used up. NULL means it may still be there.
ALTER TABLE purchases ADD COLUMN used_at TIMESTAMPTZ;
-- "Still fine, ask me later": not mentioned again until this day.
ALTER TABLE purchases ADD COLUMN snoozed_until DATE;
ALTER TABLE stock_items ADD COLUMN snoozed_until DATE;

-- What the household has said about how long things keep, over the built-in guesses.
-- By name rather than ingredient, as many things on a shopping list aren't in the ingredient library.
CREATE TABLE keep_times (
    household_id BIGINT  NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    name_key     TEXT    NOT NULL,
    name         TEXT    NOT NULL,
    days         INT     CHECK (days BETWEEN 1 AND 60),
    hidden       BOOLEAN NOT NULL DEFAULT false,
    PRIMARY KEY (household_id, name_key)
);
