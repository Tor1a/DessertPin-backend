-- 자동 외부 수요 신호의 관찰 시각을 비교 구간 시작일에서 끝날(시작일 + 6일)로 옮긴다. 수동 입력은 그대로 둔다.
UPDATE menu_signals SET observed_at = observed_at + interval '6 days'
WHERE signal_type = 'EXTERNAL_DEMAND' AND source_key = 'naver-datalab'
  AND evidence_url = 'https://datalab.naver.com/keyword/trendSearch.naver';
UPDATE menu_trend_snapshots SET last_signal_observed_at = last_signal_observed_at + interval '6 days'
WHERE source = 'naver-datalab' AND last_signal_observed_at IS NOT NULL;
UPDATE menus m SET first_signal_at = (SELECT min(observed_at) FROM menu_signals s WHERE s.menu_id = m.id)
WHERE EXISTS (SELECT 1 FROM menu_signals s WHERE s.menu_id = m.id);
