ALTER TABLE stores ADD COLUMN first_published_at TIMESTAMPTZ;

UPDATE stores SET first_published_at = now() WHERE is_published;
