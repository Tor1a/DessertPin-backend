-- 판매 줄을 처음 지도에 올린 시각. 판매를 재개해도 바꾸지 않는다(published_at은 가장 최근 등재 시각).
ALTER TABLE store_menus ADD COLUMN first_published_at TIMESTAMPTZ;
UPDATE store_menus SET first_published_at = published_at WHERE published_at IS NOT NULL;
-- 메뉴가 후보에서 처음 공개 상태로 바뀐 시각. 재유행해도 바꾸지 않는다(trending_at은 가장 최근).
ALTER TABLE menus ADD COLUMN first_published_at TIMESTAMPTZ;
UPDATE menus SET first_published_at = coalesce(trending_at, status_changed_at) WHERE status <> 'CANDIDATE';
