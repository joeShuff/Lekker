-- Parts of Lekker a household can turn off. Only the apps hide them: the data stays, and so does the API.
ALTER TABLE households
    ADD COLUMN plan_enabled     BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN shopping_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN freezer_enabled  BOOLEAN NOT NULL DEFAULT TRUE;
