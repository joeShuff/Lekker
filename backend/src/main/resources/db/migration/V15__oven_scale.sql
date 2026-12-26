-- How a household likes to read oven temperatures: celsius, fan (Celsius in a fan oven) or fahrenheit.
ALTER TABLE households ADD COLUMN oven_scale TEXT NOT NULL DEFAULT 'celsius';
