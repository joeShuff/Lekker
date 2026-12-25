-- Shops' loyalty cards, shared by the household, to show at the till.
CREATE TABLE loyalty_cards (
    id           BIGSERIAL PRIMARY KEY,
    household_id BIGINT      NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    name         TEXT        NOT NULL,
    -- Exactly what the barcode says, which is what a till reads.
    number       TEXT        NOT NULL,
    -- The kind of barcode, such as QR_CODE or EAN_13. NULL is a card with only a number.
    format       TEXT,
    -- Like #00539F, so a card is easy to spot.
    colour       TEXT        NOT NULL,
    -- Offered on the shopping list while shopping here.
    shop_id      BIGINT      REFERENCES shops (id) ON DELETE SET NULL,
    note         TEXT,
    created_at   TIMESTAMPTZ NOT NULL
);
CREATE INDEX loyalty_cards_household_idx ON loyalty_cards (household_id);
