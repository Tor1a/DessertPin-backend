CREATE TABLE discovery_posts (
  link_hash CHAR(64) PRIMARY KEY,
  post_date DATE NOT NULL,
  seen_at TIMESTAMPTZ NOT NULL
);
CREATE TABLE discovery_terms (
  id BIGSERIAL PRIMARY KEY,
  term TEXT NOT NULL UNIQUE,
  first_seen_date DATE NOT NULL,
  classification TEXT NOT NULL DEFAULT 'UNCLASSIFIED'
    CHECK (classification IN ('UNCLASSIFIED','MENU','NOT_MENU')),
  classified_at TIMESTAMPTZ,
  classifier TEXT,
  classify_attempts INT NOT NULL DEFAULT 0,
  decision TEXT NOT NULL DEFAULT 'PENDING'
    CHECK (decision IN ('PENDING','REGISTERED','MERGED','DISMISSED')),
  decided_at TIMESTAMPTZ,
  menu_id INT REFERENCES menus(id) ON DELETE SET NULL,
  example_titles TEXT[] NOT NULL DEFAULT '{}'
);
CREATE TABLE discovery_term_daily (
  term_id BIGINT NOT NULL REFERENCES discovery_terms(id) ON DELETE CASCADE,
  post_date DATE NOT NULL,
  post_count INT NOT NULL,
  PRIMARY KEY (term_id, post_date)
);
CREATE INDEX discovery_term_daily_date_idx ON discovery_term_daily (post_date);
CREATE TABLE discovery_runs (
  id BIGSERIAL PRIMARY KEY,
  started_at TIMESTAMPTZ NOT NULL,
  finished_at TIMESTAMPTZ,
  posts_fetched INT NOT NULL DEFAULT 0,
  new_posts INT NOT NULL DEFAULT 0,
  terms_classified INT NOT NULL DEFAULT 0,
  collect_status TEXT NOT NULL,   -- OK, SKIPPED, RATE_LIMITED, AUTH_FAILED, FAILED
  classify_status TEXT NOT NULL   -- OK, SKIPPED, FAILED
);
