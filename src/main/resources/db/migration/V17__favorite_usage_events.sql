-- 관심 저장·해제 횟수만 센다. 무엇을 저장했는지는 남기지 않으므로 이 두 종류는 menu_id가 비어 있다.
ALTER TABLE usage_events DROP CONSTRAINT usage_events_event_type_check;
ALTER TABLE usage_events ADD CONSTRAINT usage_events_event_type_check CHECK (event_type IN
  ('MENU_VIEW','AREA_MENU_VIEW','DIRECTIONS_CLICK','ORDER_CLICK','INSTAGRAM_CLICK','FAVORITE_ADD','FAVORITE_REMOVE'));
ALTER TABLE usage_events ALTER COLUMN menu_id DROP NOT NULL;
ALTER TABLE usage_events ADD CONSTRAINT usage_events_menu_required
  CHECK (event_type IN ('FAVORITE_ADD','FAVORITE_REMOVE') OR menu_id IS NOT NULL);
