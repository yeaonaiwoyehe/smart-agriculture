-- Only use in a disposable B-16 database after deploy/sql/mysql.
-- Ten groups of synthetic identities. Use a fresh group for each run (or rebuild the database).
INSERT INTO sys_user (user_name, nick_name, phonenumber, status, create_by)
WITH RECURSIVE seq(n) AS (SELECT 1 UNION ALL SELECT n+1 FROM seq WHERE n < 200),
test_groups(g) AS (SELECT 0 UNION ALL SELECT g+1 FROM test_groups WHERE g < 9)
SELECT concat('b16_', g, '_', n), concat('B16-', g, '-', n),
       concat('990016', g, lpad(n,4,'0')), '1', 'b16-fixture'
FROM test_groups CROSS JOIN seq
WHERE NOT EXISTS (
  SELECT 1 FROM sys_user u WHERE u.phonenumber = concat('990016', g, lpad(n,4,'0'))
);
