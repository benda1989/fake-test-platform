-- Additive migration for both existing demo installations and disposable test databases.
CREATE TABLE IF NOT EXISTS community_ai_action (
  request_id char(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
  user_id varchar(100) NOT NULL,
  login_hash char(64) NOT NULL,
  session_id varchar(64) NOT NULL,
  source varchar(20) NOT NULL,
  tool_name varchar(40) NOT NULL,
  params_json json,
  target_hash char(64) NOT NULL,
  expires_at datetime(3) NOT NULL,
  state varchar(16) NOT NULL DEFAULT 'pending',
  receipt json,
  create_time datetime(3) DEFAULT CURRENT_TIMESTAMP(3),
  INDEX pending_by_owner(user_id,state,expires_at)
) ENGINE=InnoDB;

-- MySQL 8 does not support ADD COLUMN IF NOT EXISTS.
SET @upgrade = IF(
  EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE()
    AND table_name='community_ai_audit' AND column_name='request_id'),
  'SELECT 1',
  'ALTER TABLE community_ai_audit ADD COLUMN source varchar(20), ADD COLUMN request_id char(36),
     ADD COLUMN object_id varchar(32), ADD INDEX audit_request(request_id)'
);
PREPARE ddl FROM @upgrade;
EXECUTE ddl;
DEALLOCATE PREPARE ddl;

-- Only the user's explicitly saved preference text is durable.
CREATE TABLE IF NOT EXISTS community_ai_preference (
  user_id varchar(100) NOT NULL PRIMARY KEY,
  preference varchar(240) NOT NULL,
  updated_at datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
