-- The demo and each isolated stack keep their own data and attachment lifecycle.
CREATE TABLE IF NOT EXISTS community_file (
  id char(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
  uploader varchar(100) NOT NULL,
  filename varchar(150) NOT NULL,
  mime varchar(100) NOT NULL,
  size_bytes int unsigned NOT NULL,
  payload longblob NOT NULL,
  created_at datetime DEFAULT CURRENT_TIMESTAMP,
  kind varchar(12),
  object_id bigint,
  INDEX attached(kind,object_id),
  INDEX staged(kind,created_at),
  INDEX user_uploads(uploader,kind)
) ENGINE=InnoDB;
