-- MySQL 8. Each ALTER adds all optional columns for one table atomically.
-- NULL HTML means render the original text as text. No data rewrite needed.
-- attachment_ids contains only non-inline attachments, up to 10 UUIDs.

SET @rich_ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE()
         AND table_name='community_post' AND column_name='content_html'),
  'SELECT 1',
  'ALTER TABLE community_post ADD COLUMN content_html MEDIUMTEXT,
      ADD COLUMN attachment_ids VARCHAR(370) CHARACTER SET ascii COLLATE ascii_bin'
);
PREPARE rich_upgrade FROM @rich_ddl;
EXECUTE rich_upgrade;
DEALLOCATE PREPARE rich_upgrade;

SET @rich_ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE()
         AND table_name='community_post_reply' AND column_name='content_html'),
  'SELECT 1',
  'ALTER TABLE community_post_reply ADD COLUMN content_html MEDIUMTEXT,
      ADD COLUMN attachment_ids VARCHAR(370) CHARACTER SET ascii COLLATE ascii_bin'
);
PREPARE rich_upgrade FROM @rich_ddl;
EXECUTE rich_upgrade;
DEALLOCATE PREPARE rich_upgrade;

SET @rich_ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE()
         AND table_name='community_issue' AND column_name='content_html'),
  'SELECT 1',
  'ALTER TABLE community_issue ADD COLUMN content_html MEDIUMTEXT,
      ADD COLUMN attachment_ids VARCHAR(370) CHARACTER SET ascii COLLATE ascii_bin'
);
PREPARE rich_upgrade FROM @rich_ddl;
EXECUTE rich_upgrade;
DEALLOCATE PREPARE rich_upgrade;

SET @rich_ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE()
         AND table_name='community_feedback_handle' AND column_name='content_html'),
  'SELECT 1',
  'ALTER TABLE community_feedback_handle ADD COLUMN content_html MEDIUMTEXT,
      ADD COLUMN attachment_ids VARCHAR(370) CHARACTER SET ascii COLLATE ascii_bin'
);
PREPARE rich_upgrade FROM @rich_ddl;
EXECUTE rich_upgrade;
DEALLOCATE PREPARE rich_upgrade;

SET @rich_ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE()
         AND table_name='community_test_activity' AND column_name='content_html'),
  'SELECT 1',
  'ALTER TABLE community_test_activity ADD COLUMN content_html MEDIUMTEXT,
      ADD COLUMN attachment_ids VARCHAR(370) CHARACTER SET ascii COLLATE ascii_bin, ADD COLUMN requirement_html MEDIUMTEXT, ADD COLUMN arrangement_html MEDIUMTEXT'
);
PREPARE rich_upgrade FROM @rich_ddl;
EXECUTE rich_upgrade;
DEALLOCATE PREPARE rich_upgrade;
