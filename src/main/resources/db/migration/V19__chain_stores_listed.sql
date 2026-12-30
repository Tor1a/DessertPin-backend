-- 체인 지점도 개인 매장처럼 지도에 올리고 조사한다. 편의점은 브랜드 안내(menu_chain_notes)로만 다룬다
DROP INDEX idx_stores_check_queue;
CREATE INDEX idx_stores_check_queue ON stores(check_tier, last_checked_at NULLS FIRST)
  WHERE store_type IN ('INDEPENDENT', 'CHAIN') AND status = 'ACTIVE';

CREATE OR REPLACE VIEW public_store_menus AS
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
  AND s.store_type IN ('INDEPENDENT', 'CHAIN')
  AND m.status IN ('TRENDING','STEADY','FADING')
  AND sm.is_active
  AND sm.hidden_at IS NULL
  AND sm.last_verified_at IS NOT NULL
  AND sm.published_at <= now()
  AND (sm.starts_on IS NULL OR sm.starts_on <= (now() AT TIME ZONE 'Asia/Seoul')::date)
  AND (sm.ends_on   IS NULL OR sm.ends_on   >= (now() AT TIME ZONE 'Asia/Seoul')::date);
