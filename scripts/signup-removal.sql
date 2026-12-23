-- Only migrate obsolete statuses. Member exits and staff removals delete directly.
CREATE TABLE IF NOT EXISTS community_signup_legacy LIKE community_signup;
START TRANSACTION;
INSERT INTO community_signup_legacy
SELECT * FROM community_signup WHERE participate_status IN ('已取消','已退出') FOR UPDATE;
DELETE s FROM community_signup s
JOIN community_signup_legacy old ON old.id=s.id
WHERE s.participate_status IN ('已取消','已退出');
COMMIT;
