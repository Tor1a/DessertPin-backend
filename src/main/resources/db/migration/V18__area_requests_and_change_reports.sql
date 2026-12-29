-- 판매처가 없는 상권×메뉴의 조사 요청. 검수 대상이 아니라 조사 우선순위 집계에만 쓴다
CREATE TABLE area_requests (
  id BIGSERIAL PRIMARY KEY,
  area_id INT NOT NULL REFERENCES areas(id) ON DELETE CASCADE,
  menu_id INT NOT NULL REFERENCES menus(id) ON DELETE CASCADE,
  visitor_id UUID NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_area_requests_target ON area_requests(area_id, menu_id, created_at);
CREATE INDEX idx_area_requests_visitor ON area_requests(visitor_id, created_at);

-- 정보 수정 제보(CHANGE). 달라진 항목은 CHANGE일 때만 있다
ALTER TABLE reports DROP CONSTRAINT reports_kind_check;
ALTER TABLE reports ADD CONSTRAINT reports_kind_check CHECK (kind IN ('NEW_STORE','ENDED','CHANGE'));
ALTER TABLE reports ADD COLUMN change_field VARCHAR(20)
  CONSTRAINT reports_change_field_check CHECK (change_field IN ('PRICE','DAYS','RESERVATION','OTHER'));
ALTER TABLE reports ADD CONSTRAINT reports_change_field_kind_check
  CHECK ((kind = 'CHANGE') = (change_field IS NOT NULL));

ALTER TABLE store_rechecks DROP CONSTRAINT store_rechecks_source_kind_check;
ALTER TABLE store_rechecks ADD CONSTRAINT store_rechecks_source_kind_check
  CHECK (source_kind IN ('NEW_STORE','ENDED','CHANGE'));
