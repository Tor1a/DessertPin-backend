-- 결과 없는 검색어를 운영자가 처리한 기록. 정규화한 검색어당 한 행이다.
CREATE TABLE search_query_decisions (
  query_normalized TEXT PRIMARY KEY,
  action TEXT NOT NULL CHECK (action IN ('REGISTERED','ALIASED','EVIDENCE','DISMISSED')),
  menu_id INT REFERENCES menus(id) ON DELETE SET NULL,
  searches_at_decision INT NOT NULL,
  decided_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_search_query_decisions_decided ON search_query_decisions(decided_at DESC);
