-- 익명 이용 기록. 방문자를 가리키는 값은 클라이언트가 만든 무작위 UUID뿐이다.
CREATE TABLE usage_events (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  visitor_id UUID NOT NULL,
  event_type TEXT NOT NULL CHECK (event_type IN
    ('MENU_VIEW','AREA_MENU_VIEW','DIRECTIONS_CLICK','ORDER_CLICK','INSTAGRAM_CLICK')),
  menu_id INT NOT NULL REFERENCES menus(id) ON DELETE CASCADE,
  area_id INT REFERENCES areas(id) ON DELETE CASCADE,
  store_id UUID REFERENCES stores(id) ON DELETE CASCADE,
  public_store_count INT,                   -- AREA_MENU_VIEW를 기록할 때의 공개 판매처 수
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_usage_events_type ON usage_events(event_type, created_at);
CREATE INDEX idx_usage_events_visitor ON usage_events(visitor_id, created_at);

-- 체인·편의점 판매 정보를 관리자 화면에서 다루기 위한 열
ALTER TABLE menu_chain_notes ADD COLUMN id BIGINT GENERATED ALWAYS AS IDENTITY UNIQUE;
ALTER TABLE menu_chain_notes ADD COLUMN product_name TEXT;
ALTER TABLE menu_chain_notes ADD COLUMN match_type TEXT NOT NULL DEFAULT 'SIMILAR'
  CHECK (match_type IN ('SAME','SIMILAR'));
