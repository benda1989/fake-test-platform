SET NAMES utf8mb4;
SET @ddl=IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE()
 AND table_name='community_test_activity' AND column_name='feedback_type'),'SELECT 1',
 'ALTER TABLE community_test_activity ADD product_code varchar(100), ADD product_version varchar(50),
 ADD activity_type varchar(32), ADD category_id bigint, ADD feedback_type varchar(20),
 ADD legacy_route int NOT NULL DEFAULT 0, ADD route_locked int NOT NULL DEFAULT 0,
 ADD INDEX(product_code), ADD INDEX(category_id), ADD INDEX(activity_type)');
PREPARE r6 FROM @ddl;
EXECUTE r6;
DEALLOCATE PREPARE r6;
CREATE TABLE IF NOT EXISTS community_activity_type (
 id varchar(32) PRIMARY KEY, name varchar(50) NOT NULL UNIQUE, sort_no int NOT NULL, enabled int NOT NULL
);
CREATE TABLE IF NOT EXISTS community_issue_scope (
 role_id varchar(32) PRIMARY KEY, mode varchar(12) NOT NULL, fallback int NOT NULL DEFAULT 0,
 FOREIGN KEY(role_id) REFERENCES community_role(role_id) ON DELETE CASCADE
);
CREATE TABLE IF NOT EXISTS community_scope_group (
 id varchar(32) PRIMARY KEY, dimension varchar(12) NOT NULL, name varchar(50) NOT NULL,
 UNIQUE(dimension,name)
);
CREATE TABLE IF NOT EXISTS community_scope_member (
 group_id varchar(32) NOT NULL, item varchar(100) NOT NULL,
 PRIMARY KEY(group_id,item), INDEX(item,group_id),
 FOREIGN KEY(group_id) REFERENCES community_scope_group(id) ON DELETE CASCADE
);
CREATE TABLE IF NOT EXISTS community_role_issue_rule (
 id bigint AUTO_INCREMENT PRIMARY KEY, role_id varchar(32) NOT NULL, issue_type varchar(20) NOT NULL,
 category_mode varchar(12) NOT NULL, product_mode varchar(12) NOT NULL,
 category_group varchar(32), product_group varchar(32),
 FOREIGN KEY(role_id) REFERENCES community_issue_scope(role_id) ON DELETE CASCADE,
 FOREIGN KEY(category_group) REFERENCES community_scope_group(id),
 FOREIGN KEY(product_group) REFERENCES community_scope_group(id)
);
CREATE TABLE IF NOT EXISTS community_rule_item (
 rule_id bigint NOT NULL, dimension varchar(12) NOT NULL, item varchar(100) NOT NULL,
 PRIMARY KEY(rule_id,dimension,item), INDEX(dimension,item),
 FOREIGN KEY(rule_id) REFERENCES community_role_issue_rule(id) ON DELETE CASCADE
);
START TRANSACTION;
INSERT IGNORE INTO sys_permission(id,parent_id,name,menu_type,perms,perms_type,status,is_route,del_flag)
VALUES ('gg_activity_type','gg_events','维护活动类型',2,'community:activity:type','1','1',0,0);
-- Snapshot legacy access once. Never promote a later role with missing scope.
SET @first6=NOT EXISTS(SELECT 1 FROM community_revision WHERE area='iteration06');
INSERT IGNORE INTO sys_role_permission(id,role_id,permission_id)
 SELECT 'gg_admin_type','gg_admin','gg_activity_type' WHERE @first6;
INSERT IGNORE INTO community_activity_type
 SELECT * FROM (SELECT 'feature' id,'新功能体验' name,1 seq,1 enabled UNION ALL SELECT 'regression','版本回归',2,1
 UNION ALL SELECT 'compatibility','兼容性测试',3,1 UNION ALL SELECT 'usability','易用性测试',4,1) types WHERE @first6;
INSERT IGNORE INTO community_issue_scope(role_id,mode,fallback)
 SELECT r.role_id,'all',r.role_id='gg_company' FROM community_role r
 JOIN sys_role_permission rp ON rp.role_id=r.role_id JOIN sys_permission p ON p.id=rp.permission_id
 WHERE @first6 AND p.perms='community:issues:view' AND p.del_flag=0 AND p.status='1';
UPDATE community_test_activity SET legacy_route=1,update_time=update_time
 WHERE @first6 AND status IN ('自动','发布','待测试','进行中') AND product_code IS NULL;
INSERT IGNORE INTO community_revision(area) VALUES ('iteration06');
COMMIT;
