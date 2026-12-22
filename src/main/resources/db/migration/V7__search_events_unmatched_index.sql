CREATE INDEX idx_search_zero_result ON search_events(created_at) WHERE result_count = 0;
