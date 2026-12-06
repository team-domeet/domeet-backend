-- 로컬 전용 fixture. Flyway·애플리케이션 시작 시 자동 실행하지 않는다.
BEGIN;

INSERT INTO regions (code, name, parent_code, level, is_active)
VALUES ('fixture-dong', '개발용 테스트동', NULL, 'EUPMYEONDONG', true)
ON CONFLICT (code) DO NOTHING;

INSERT INTO interests (id, name, display_order, is_active)
VALUES (32001, '개발 관심1', 32001, true),
       (32002, '개발 관심2', 32002, true),
       (32003, '개발 관심3', 32003, true),
       (32004, '개발 관심4', 32004, true),
       (32005, '개발 관심5', 32005, true)
ON CONFLICT (id) DO NOTHING;

COMMIT;
