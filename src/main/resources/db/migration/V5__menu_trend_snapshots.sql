-- 메뉴별 외부 검색 추이의 최신 결과 1건. 출처마다 한 행이고 조회할 때마다 덮어쓴다.
CREATE TABLE menu_trend_snapshots (
  menu_id INT NOT NULL REFERENCES menus(id) ON DELETE CASCADE,
  source TEXT NOT NULL,
  fetched_at TIMESTAMPTZ NOT NULL,
  start_date DATE,
  end_date DATE,
  recent_avg DOUBLE PRECISION NOT NULL,
  baseline_avg DOUBLE PRECISION NOT NULL,
  rise_ratio DOUBLE PRECISION,              -- 기준 평균이 0이면 null
  is_rising BOOLEAN NOT NULL,
  weekly_averages DOUBLE PRECISION[] NOT NULL, -- 8개, 오래된 주부터
  keywords TEXT[] NOT NULL,
  last_signal_observed_at TIMESTAMPTZ,      -- 마지막 자동 신호의 관측 시각. 신호가 지워져도 중복 판단에 쓴다
  PRIMARY KEY (menu_id, source)
);
