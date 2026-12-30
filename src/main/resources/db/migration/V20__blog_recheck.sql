ALTER TABLE store_menus
  ADD COLUMN auto_checked_at TIMESTAMPTZ,
  ADD COLUMN verified_by TEXT CHECK (verified_by IN ('MANUAL','AUTO')),
  ADD COLUMN auto_miss_count INT NOT NULL DEFAULT 0,
  ADD COLUMN auto_hidden_at TIMESTAMPTZ;
CREATE INDEX idx_store_menus_auto_queue ON store_menus(auto_checked_at NULLS FIRST, last_verified_at NULLS FIRST) WHERE is_active;
CREATE TABLE blog_recheck_runs (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  started_at TIMESTAMPTZ NOT NULL,
  finished_at TIMESTAMPTZ,
  attempted INT NOT NULL DEFAULT 0,
  verified INT NOT NULL DEFAULT 0,
  hidden INT NOT NULL DEFAULT 0,
  revived INT NOT NULL DEFAULT 0,
  searches INT NOT NULL DEFAULT 0,
  quota_hit BOOLEAN NOT NULL DEFAULT false,
  error TEXT
);
CREATE INDEX idx_blog_recheck_runs_started ON blog_recheck_runs(started_at DESC);
