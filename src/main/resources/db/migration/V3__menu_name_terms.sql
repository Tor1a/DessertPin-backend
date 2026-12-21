-- 기존 메뉴의 대표명을 표기(ALIAS)로 넣는다. 정규화 값이 겹치는 메뉴는 먼저 들어간 쪽만 남긴다
INSERT INTO menu_terms (term_normalized, menu_id, relation)
SELECT lower(regexp_replace(name, '\s', '', 'g')), id, 'ALIAS'
FROM menus
WHERE lower(regexp_replace(name, '\s', '', 'g')) <> ''
ORDER BY id
ON CONFLICT DO NOTHING;
