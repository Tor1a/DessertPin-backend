-- 상권: 행정 코드가 아니라 유저가 검색하는 이름. 운영자가 정의한다.
CREATE TABLE areas (
  id SERIAL PRIMARY KEY,
  slug TEXT UNIQUE NOT NULL,
  name TEXT NOT NULL,
  center_lat DOUBLE PRECISION NOT NULL CHECK (center_lat BETWEEN -90 AND 90),
  center_lng DOUBLE PRECISION NOT NULL CHECK (center_lng BETWEEN -180 AND 180)
);

CREATE TABLE stores (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  kakao_place_id TEXT UNIQUE,               -- 길찾기 딥링크용 (약관 확인 후 사용)
  license_source TEXT,                      -- 인허가 데이터 출처 (예: 'BAKERY', 'REST_CAFE')
  license_no TEXT,                          -- 인허가 관리번호. 일괄 입력의 UPSERT 키, 폐업 대조
  name TEXT NOT NULL,
  address TEXT NOT NULL,
  lat DOUBLE PRECISION NOT NULL CHECK (lat BETWEEN -90 AND 90),   -- WGS84
  lng DOUBLE PRECISION NOT NULL CHECK (lng BETWEEN -180 AND 180),
  instagram_handle TEXT,                    -- 지점들이 계정을 공유하므로 UNIQUE 아님
  business_hours TEXT,                      -- 표시용 텍스트
  status TEXT NOT NULL DEFAULT 'ACTIVE'
    CHECK (status IN ('ACTIVE','TEMP_CLOSED','CLOSED')),
  store_type TEXT NOT NULL DEFAULT 'UNKNOWN' -- INDEPENDENT만 핀으로 올린다
    CHECK (store_type IN ('UNKNOWN','INDEPENDENT','CHAIN','CONVENIENCE')),
  check_tier TEXT NOT NULL DEFAULT 'WEEKLY' -- 조사 주기 (5장)
    CHECK (check_tier IN ('FREQUENT','WEEKLY','MONTHLY')),
  last_checked_at TIMESTAMPTZ,
  is_published BOOLEAN NOT NULL DEFAULT false, -- 검수 전 매장, 점주 삭제 요청 매장은 비노출
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  -- 출처와 관리번호는 함께 있거나 함께 없다. 둘 다 NULL인 행은 고유 제약에 걸리지 않는다
  CHECK ((license_source IS NULL) = (license_no IS NULL)),
  UNIQUE (license_source, license_no)
);
CREATE INDEX idx_stores_instagram ON stores(instagram_handle);
CREATE INDEX idx_stores_check_queue ON stores(check_tier, last_checked_at NULLS FIRST)
  WHERE store_type = 'INDEPENDENT' AND status = 'ACTIVE';

-- 한 매장이 여러 상권에 속할 수 있다
CREATE TABLE store_areas (
  store_id UUID REFERENCES stores(id),
  area_id INT REFERENCES areas(id),
  PRIMARY KEY (store_id, area_id)
);
CREATE INDEX idx_store_areas_area ON store_areas(area_id, store_id);

-- 검색어 사전. 표기 변형과 관련 브랜드를 구분한다
-- 브랜드 하나는 여러 메뉴에 연결될 수 있고, 표기 변형은 메뉴 하나에만 연결된다
CREATE TABLE menu_terms (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY, -- enum이 든 복합 PK를 피하려는 대리키
  term_normalized TEXT NOT NULL,            -- 공백 제거·소문자 정규화. 대표명도 함께 넣는다
  menu_id INT NOT NULL REFERENCES menus(id) ON DELETE CASCADE,
  relation TEXT NOT NULL
    CHECK (relation IN ('ALIAS','RELATED_BRAND')),
  UNIQUE (term_normalized, menu_id, relation)
);
CREATE UNIQUE INDEX uq_menu_alias ON menu_terms(term_normalized) WHERE relation = 'ALIAS';
CREATE INDEX idx_menu_terms_menu ON menu_terms(menu_id);

-- 유행 판정 근거 기록
CREATE TABLE menu_signals (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  menu_id INT NOT NULL REFERENCES menus(id),
  signal_type TEXT NOT NULL CHECK (signal_type IN
    ('SUPPLY','EXTERNAL_DEMAND','INTERNAL_DEMAND','OBSERVATION')),
  source_key TEXT,                          -- 원출처 식별값. 같은 출처의 재인용을 한 건으로 세기 위함
  evidence_url TEXT,
  note TEXT,
  observed_at TIMESTAMPTZ NOT NULL,
  -- 매장 출시와 직접 관찰은 원출처가 있어야 독립 근거로 셀 수 있다
  CHECK (signal_type NOT IN ('SUPPLY','OBSERVATION') OR source_key IS NOT NULL)
);
CREATE INDEX idx_menu_signals_menu ON menu_signals(menu_id, observed_at);

-- 프랜차이즈·편의점 출시를 메뉴 페이지에 한 줄로 적기 위한 기록
CREATE TABLE menu_chain_notes (
  menu_id INT NOT NULL REFERENCES menus(id),
  brand_name TEXT NOT NULL,
  source_url TEXT NOT NULL,
  checked_on DATE NOT NULL,
  PRIMARY KEY (menu_id, brand_name)
);

-- 검수를 거친 판매 관계
CREATE TABLE store_menus (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  store_id UUID NOT NULL REFERENCES stores(id),
  menu_id INT NOT NULL REFERENCES menus(id),
  display_name TEXT,                        -- NULL = 기본 행
  price INTEGER CHECK (price >= 0),         -- 선택 입력
  starts_on DATE,
  ends_on DATE,
  purchase_mode TEXT NOT NULL DEFAULT 'UNKNOWN'
    CHECK (purchase_mode IN ('UNKNOWN','WALK_IN','RESERVATION','DELIVERY_ONLY')),
  sale_note TEXT,                           -- '금·토만' 같은 판매 조건
  source_type TEXT NOT NULL
    CHECK (source_type IN ('PUBLIC_POST','OWNER_SUBMISSION','VISIT')),
  source_url TEXT,                          -- 공개 게시물이면 필수
  source_published_at TIMESTAMPTZ,          -- 근거 게시물이 올라온 시각. 공개 게시물이면 필수
  first_seen_on DATE,                       -- 운영자가 처음 확인한 날
  last_verified_at TIMESTAMPTZ,             -- NULL = 미검증
  published_at TIMESTAMPTZ,                 -- 지도에 공개한 시각
  is_active BOOLEAN NOT NULL DEFAULT true,  -- 판매 종료를 확인했을 때만 false. 삭제하지 않는다
  hidden_at TIMESTAMPTZ,                    -- 종료는 아니지만 목록에서 내린 시각
  hidden_reason TEXT                        -- STALE = 근거 미발견 연속, ADMIN = 운영자가 내림(점주 요청 포함)
    CHECK (hidden_reason IN ('STALE','ADMIN')),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (store_id, menu_id, display_name),
  CHECK ((hidden_at IS NULL) = (hidden_reason IS NULL)),
  CHECK (ends_on IS NULL OR starts_on IS NULL OR ends_on >= starts_on),
  CHECK (source_type <> 'PUBLIC_POST'
    OR (source_url IS NOT NULL AND source_published_at IS NOT NULL))
);
CREATE UNIQUE INDEX uq_store_menu_default
  ON store_menus(store_id, menu_id) WHERE display_name IS NULL;
CREATE INDEX idx_store_menus_menu
  ON store_menus(menu_id, store_id) WHERE is_active;

-- 조사 기록: 어떤 매장에서 어떤 메뉴를 찾아봤고 결과가 무엇이었나
CREATE TABLE menu_checks (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  check_session_id UUID NOT NULL,           -- 매장 한 곳을 한 번 조사한 단위. 화면에서 만들어 보낸다
  store_id UUID NOT NULL REFERENCES stores(id),
  menu_id INT NOT NULL REFERENCES menus(id),
  result TEXT NOT NULL
    CHECK (result IN ('FOUND','NOT_FOUND','ENDED','INCONCLUSIVE')),
  source_url TEXT,
  checked_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (check_session_id, menu_id)        -- 같은 조사가 두 번 제출돼도 한 번만 기록된다
);
CREATE INDEX idx_menu_checks_latest
  ON menu_checks(store_id, menu_id, checked_at DESC, id DESC);

-- 검색 기록: 사전에 없는 검색어가 유행 감지 신호다
CREATE TABLE search_events (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  query_normalized TEXT NOT NULL,
  menu_id INT REFERENCES menus(id),         -- NULL = 사전에 없는 검색어
  area_id INT REFERENCES areas(id),         -- 좌표가 아니라 상권 단위로만 남긴다
  result_count INT NOT NULL CHECK (result_count >= 0),
  is_request BOOLEAN NOT NULL DEFAULT false, -- "이 메뉴 찾아주세요" 버튼
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_search_unmatched
  ON search_events(query_normalized, created_at) WHERE menu_id IS NULL;

-- 동네 상륙 알림 신청
CREATE TABLE arrival_alerts (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  menu_id INT NOT NULL REFERENCES menus(id),
  area_id INT NOT NULL REFERENCES areas(id),
  contact TEXT NOT NULL,                    -- 개인정보. 발송 후 보존 기한을 정해 삭제한다
  unsubscribe_token UUID NOT NULL UNIQUE DEFAULT gen_random_uuid(),
  confirmed_at TIMESTAMPTZ,                 -- 연락처 확인 시각
  notified_at TIMESTAMPTZ,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (menu_id, area_id, contact)
);

-- 유저 제보: 전부 운영자 검수를 거친다
CREATE TABLE reports (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  store_id UUID REFERENCES stores(id),
  store_menu_id UUID REFERENCES store_menus(id),
  report_type TEXT NOT NULL
    CHECK (report_type IN ('NEW_STORE','NEW_MENU','MENU_ENDED','CLOSED','WRONG_INFO')),
  payload JSONB NOT NULL DEFAULT '{}'::jsonb,
  evidence_url TEXT,
  reporter_hash TEXT NOT NULL,
  status TEXT NOT NULL DEFAULT 'PENDING'
    CHECK (status IN ('PENDING','APPROVED','REJECTED')),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  reviewed_at TIMESTAMPTZ,
  CHECK (report_type <> 'MENU_ENDED' OR store_menu_id IS NOT NULL),
  CHECK (report_type NOT IN ('CLOSED','NEW_MENU') OR store_id IS NOT NULL)
);
CREATE INDEX idx_reports_pending ON reports(created_at) WHERE status = 'PENDING';

-- 공개 조건을 한곳에 모은다. 홈, 지도, SEO 페이지, 타임라인이 모두 이 View를 쓴다
CREATE VIEW public_store_menus AS
SELECT
  sm.id AS store_menu_id, sm.store_id, sm.menu_id,
  s.name AS store_name, s.lat, s.lng,
  m.name AS menu_name,
  sm.purchase_mode, sm.sale_note,
  -- 점주가 비공개로 보낸 자료의 링크는 내보내지 않는다
  CASE WHEN sm.source_type = 'PUBLIC_POST' THEN sm.source_url END AS source_url,
  sm.first_seen_on, sm.last_verified_at, sm.published_at
FROM store_menus sm
JOIN stores s ON s.id = sm.store_id
JOIN menus m ON m.id = sm.menu_id
WHERE s.is_published
  AND s.status = 'ACTIVE'
  AND s.store_type = 'INDEPENDENT'
  AND m.status IN ('TRENDING','STEADY','FADING')
  AND sm.is_active
  AND sm.hidden_at IS NULL
  AND sm.last_verified_at IS NOT NULL
  AND sm.published_at <= now()
  AND (sm.starts_on IS NULL OR sm.starts_on <= (now() AT TIME ZONE 'Asia/Seoul')::date)
  AND (sm.ends_on   IS NULL OR sm.ends_on   >= (now() AT TIME ZONE 'Asia/Seoul')::date);
