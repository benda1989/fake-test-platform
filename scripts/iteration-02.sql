SET NAMES utf8mb4;
INSERT IGNORE INTO sys_permission(id,parent_id,name,menu_type,perms,perms_type,status,is_route,del_flag)
VALUES ('gg_users','gg_0','社区用户管理',2,'community:users:manage','1','1',0,0);
INSERT IGNORE INTO sys_role_permission(id,role_id,permission_id) VALUES ('gg_users_a','gg_admin','gg_users');

CREATE TABLE IF NOT EXISTS community_account (
 user_id varchar(64) PRIMARY KEY, login_name varchar(64) NOT NULL UNIQUE, email varchar(254) UNIQUE,
 muted_until datetime, mute_reason varchar(200), blocked int NOT NULL DEFAULT 0, block_reason varchar(200),
 version int NOT NULL DEFAULT 0, generation int NOT NULL DEFAULT 0
);
INSERT IGNORE INTO community_account(user_id,login_name) SELECT DISTINCT u.id,u.username FROM sys_user u
 JOIN sys_user_role r ON r.user_id=u.id WHERE r.role_id IN ('gg_user','gg_company','gg_admin');
CREATE TABLE IF NOT EXISTS community_alias (login_name varchar(64) PRIMARY KEY, user_id varchar(64) NOT NULL);
INSERT IGNORE INTO community_alias SELECT login_name,user_id FROM community_account;
CREATE TABLE IF NOT EXISTS community_login (
 digest char(64) PRIMARY KEY,user_id varchar(64) NOT NULL,generation int NOT NULL, created datetime DEFAULT CURRENT_TIMESTAMP, INDEX(user_id)
);
CREATE TABLE IF NOT EXISTS community_mail (
 user_id varchar(64), purpose varchar(12),email varchar(254) NOT NULL,digest char(64) UNIQUE,
 sent datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,PRIMARY KEY(user_id,purpose)
);
CREATE TABLE IF NOT EXISTS community_moderation (
 id bigint AUTO_INCREMENT PRIMARY KEY,user_id varchar(64),operator_id varchar(64),operation varchar(12),
 reason varchar(200),note varchar(500),source varchar(80),previous_state varchar(255),next_state varchar(255),
 started datetime DEFAULT CURRENT_TIMESTAMP,expires datetime,INDEX(user_id,id)
);
CREATE TABLE IF NOT EXISTS community_picture (
 kind varchar(16),target varchar(64),version char(36) UNIQUE,thumbnail mediumblob NOT NULL,PRIMARY KEY(kind,target)
);
CREATE TABLE IF NOT EXISTS community_like (
 user_id varchar(64),kind varchar(16),target bigint,liked_at datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY(user_id,kind,target),INDEX(kind,target,liked_at)
);
CREATE TABLE IF NOT EXISTS community_dashboard (
 user_id varchar(64) PRIMARY KEY,version int NOT NULL DEFAULT 0,cards json,previous json
);
SET @ddl=IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='community_post_reply' AND column_name='floor_no'),'SELECT 1',
'ALTER TABLE community_post_reply ADD floor_no bigint, ADD UNIQUE KEY post_floor(post_id,floor_no), ADD KEY post_visible(post_id,del_flag,create_time)');
PREPARE migration FROM @ddl;
EXECUTE migration;
DEALLOCATE PREPARE migration;
UPDATE community_post_reply r JOIN (
 SELECT id,ROW_NUMBER() OVER(PARTITION BY post_id ORDER BY id) AS seq FROM community_post_reply
) n ON r.id=n.id SET r.floor_no=n.seq,r.update_time=r.update_time WHERE r.floor_no IS NULL;

SET @ddl=IF(EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='community_post' AND index_name='community_feed'),'SELECT 1',
'ALTER TABLE community_post ADD KEY community_feed(del_flag,create_time,id,category_id,circle_id), ADD KEY community_scope(del_flag,category_id,circle_id,id)');
PREPARE migration FROM @ddl;
EXECUTE migration;
DEALLOCATE PREPARE migration;
