-- "Time to buy again?": what the household has answered about things it seems to buy regularly.
-- The habits themselves are worked out from purchases, so only the answers are kept.
-- By name rather than ingredient, as many things on a shopping list aren't in the ingredient library.
CREATE TABLE rebuy_choices (
    household_id  BIGINT  NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    name_key      TEXT    NOT NULL,
    name          TEXT    NOT NULL,
    -- "Not yet": not suggested again until this day.
    snoozed_until DATE,
    -- "Never suggest this".
    hidden        BOOLEAN NOT NULL DEFAULT false,
    PRIMARY KEY (household_id, name_key)
);
