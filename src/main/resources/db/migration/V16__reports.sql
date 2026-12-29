-- V2의 reports는 저장하는 기능 없이 남아 있던 표다. 새 모양으로 다시 만든다. 행이 있으면 지우지 않고 멈춘다.
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM reports) THEN
    RAISE EXCEPTION 'reports 표에 행이 있어 V16을 적용할 수 없다';
  END IF;
END $$;
DROP TABLE reports;

-- 방문자 제보. 관리자가 검수하기 전에는 공개 정보에 반영하지 않는다
CREATE TABLE reports (
  id BIGSERIAL PRIMARY KEY,
  kind VARCHAR(20) NOT NULL CHECK (kind IN ('NEW_STORE','ENDED')),
  menu_id INT NOT NULL REFERENCES menus(id) ON DELETE CASCADE,
  store_id UUID REFERENCES stores(id) ON DELETE CASCADE,
  store_name VARCHAR(50),
  area_id INT REFERENCES areas(id) ON DELETE SET NULL,
  store_link VARCHAR(300),
  seen_on DATE,
  evidence_url VARCHAR(500),
  purchase_mode VARCHAR(20) CHECK (purchase_mode IN ('UNKNOWN','WALK_IN','RESERVATION','DELIVERY_ONLY')),
  note VARCHAR(200),
  visitor_id UUID NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  status VARCHAR(20) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','ACCEPTED','REJECTED')),
  decided_at TIMESTAMPTZ,
  decision_reason VARCHAR(200),
  linked_store_id UUID REFERENCES stores(id) ON DELETE SET NULL,
  CHECK (store_id IS NOT NULL OR store_name IS NOT NULL)
);
CREATE INDEX idx_reports_pending ON reports(created_at) WHERE status = 'PENDING';
CREATE INDEX idx_reports_visitor ON reports(visitor_id, created_at);

-- 승인한 제보의 (매장, 메뉴). 조사 결과가 저장되면 지운다
CREATE TABLE store_rechecks (
  store_id UUID NOT NULL REFERENCES stores(id) ON DELETE CASCADE,
  menu_id INT NOT NULL REFERENCES menus(id) ON DELETE CASCADE,
  requested_at TIMESTAMPTZ NOT NULL,
  source_kind VARCHAR(20) NOT NULL CHECK (source_kind IN ('NEW_STORE','ENDED')),
  PRIMARY KEY (store_id, menu_id)
);
