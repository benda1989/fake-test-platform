SET NAMES utf8mb4;
CREATE TABLE IF NOT EXISTS community_profile (
 user_id varchar(64) PRIMARY KEY, bio varchar(500), expertise varchar(128), profession varchar(40), city varchar(40),
 revision int NOT NULL DEFAULT 0
);
CREATE TABLE IF NOT EXISTS community_contribution (
 issue_id bigint PRIMARY KEY, active int NOT NULL, reason varchar(500) NOT NULL,
 first_at datetime NOT NULL DEFAULT CURRENT_TIMESTAMP, revision int NOT NULL DEFAULT 1
);
CREATE TABLE IF NOT EXISTS community_like_origin (
 user_id varchar(64), kind varchar(16), target bigint, first_at datetime(3) NOT NULL,
 PRIMARY KEY(user_id,kind,target)
);
CREATE TABLE IF NOT EXISTS community_honor (
 user_id varchar(64) PRIMARY KEY, show_level int NOT NULL DEFAULT 0, show_title int NOT NULL DEFAULT 0,
 badge varchar(32) NOT NULL DEFAULT '', xp int NOT NULL DEFAULT 0, revision int NOT NULL DEFAULT 0
);
CREATE TABLE IF NOT EXISTS community_achievement (
 user_id varchar(64), code varchar(32), earned date, PRIMARY KEY(user_id,code)
);
CREATE TABLE IF NOT EXISTS community_honor_day (
 user_id varchar(64), day_key date, kind varchar(16), points int NOT NULL,
 PRIMARY KEY(user_id,day_key,kind)
);
CREATE TABLE IF NOT EXISTS community_honor_delta (
 id bigint AUTO_INCREMENT PRIMARY KEY,user_id varchar(64), day_key date, kind varchar(16), delta int NOT NULL,
 rule_version int NOT NULL DEFAULT 1, created datetime DEFAULT CURRENT_TIMESTAMP, INDEX(user_id,id)
);
CREATE TABLE IF NOT EXISTS community_honor_review (
 source_key varchar(150) PRIMARY KEY, excluded int NOT NULL, reason varchar(200), revision int NOT NULL
);
CREATE TABLE IF NOT EXISTS community_visit_day (
 user_id varchar(64) NOT NULL, day_key date NOT NULL, PRIMARY KEY(user_id,day_key)
);
START TRANSACTION;
-- Recover only known login days. Keep visits independent of session expiry and XP.
INSERT IGNORE INTO community_visit_day(user_id,day_key)
 SELECT DISTINCT user_id,DATE(created) FROM community_login
 WHERE created >= CURRENT_DATE - INTERVAL 29 DAY AND created < CURRENT_DATE + INTERVAL 1 DAY;
INSERT IGNORE INTO community_like_origin SELECT user_id,kind,target,liked_at FROM community_like WHERE kind IN ('posts','replies');
INSERT IGNORE INTO sys_permission(id,parent_id,name,menu_type,perms,perms_type,status,is_route,del_flag) VALUES
 ('gg_contribution','gg_issues','确认与撤销贡献',2,'community:feedback:honor','1','1',0,0),
 ('gg_honors','gg_0','荣耀管理',1,'community:honors:view','1','1',0,0),
 ('gg_honor_review','gg_honors','异常复核',2,'community:honors:review','1','1',0,0),
 ('gg_honor_rebuild','gg_honors','历史重算',2,'community:honors:rebuild','1','1',0,0);
INSERT IGNORE INTO sys_role_permission(id,role_id,permission_id)
 SELECT CONCAT('r7_',id),'gg_root',id FROM sys_permission WHERE id IN ('gg_honors','gg_honor_review','gg_honor_rebuild')
 AND NOT EXISTS(SELECT 1 FROM community_revision WHERE area='iteration07');
INSERT IGNORE INTO community_revision(area) VALUES ('iteration07');
COMMIT;
