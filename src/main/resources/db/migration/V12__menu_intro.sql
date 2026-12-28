ALTER TABLE menus ADD COLUMN description TEXT;
ALTER TABLE menus ADD COLUMN ingredients TEXT[] NOT NULL DEFAULT '{}';
ALTER TABLE menus ADD COLUMN textures TEXT[] NOT NULL DEFAULT '{}';
CREATE TABLE menu_photos (
  menu_id INT PRIMARY KEY REFERENCES menus(id) ON DELETE CASCADE,
  content_type TEXT NOT NULL CHECK (content_type IN ('image/jpeg','image/png','image/webp')),
  bytes BYTEA NOT NULL,
  sha256 CHAR(64) NOT NULL,
  credit TEXT NOT NULL,
  rights_confirmed_at TIMESTAMPTZ NOT NULL,
  uploaded_at TIMESTAMPTZ NOT NULL
);
CREATE TABLE menu_status_changes (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  menu_id INT NOT NULL REFERENCES menus(id) ON DELETE CASCADE,
  from_status TEXT NOT NULL,
  to_status TEXT NOT NULL,
  public_reason TEXT,
  changed_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_menu_status_changes_menu ON menu_status_changes(menu_id, changed_at DESC, id DESC);
