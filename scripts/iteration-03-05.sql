SET NAMES utf8mb4;
-- Keep the Jeecg identities, role mappings and permission mappings authoritative.
CREATE TABLE IF NOT EXISTS community_staff (
 user_id varchar(32) PRIMARY KEY, enabled int NOT NULL DEFAULT 1
);
CREATE TABLE IF NOT EXISTS community_role (
 role_id varchar(32) PRIMARY KEY, builtin int NOT NULL DEFAULT 0, enabled int NOT NULL DEFAULT 1
);
CREATE TABLE IF NOT EXISTS community_revision (
 area varchar(20) PRIMARY KEY, version int NOT NULL DEFAULT 0
);
CREATE TABLE IF NOT EXISTS community_audit (
 id bigint AUTO_INCREMENT PRIMARY KEY, area varchar(20) NOT NULL, target varchar(64) NOT NULL,
 operator_id varchar(64) NOT NULL, created datetime(3) DEFAULT CURRENT_TIMESTAMP(3),
 previous_value json, next_value json, INDEX(area,target,id)
);
CREATE TABLE IF NOT EXISTS community_site (
 id bigint AUTO_INCREMENT PRIMARY KEY, config json NOT NULL,
 operator_id varchar(64) NOT NULL, created datetime(3) DEFAULT CURRENT_TIMESTAMP(3), restored_from bigint
);
CREATE TABLE IF NOT EXISTS community_site_image (
 id char(36) PRIMARY KEY, payload mediumblob NOT NULL, owner_id varchar(64) NOT NULL, created datetime DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE IF NOT EXISTS community_site_draft (
 id int PRIMARY KEY, config json NOT NULL, operator_id varchar(64) NOT NULL, modified datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);

START TRANSACTION;
INSERT IGNORE INTO community_revision(area) VALUES ('site');
INSERT IGNORE INTO sys_role(id,role_code,role_name,tenant_id) VALUES
 ('gg_staff','gg_staff_base','工作人员前台身份',0),('gg_root','gg_access_owner','社区权限管理员',0);
INSERT IGNORE INTO community_role(role_id,builtin) VALUES ('gg_company',1),('gg_admin',1),('gg_root',1);
INSERT IGNORE INTO sys_permission(id,parent_id,name,menu_type,perms,perms_type,status,is_route,del_flag)
VALUES
 ('gg_home','gg_0','运营总览',1,'community:home:view','1','1',0,0),
 ('gg_people','gg_0','用户管理',1,'community:users:view','1','1',0,0),
 ('gg_cats','gg_0','板块管理',1,'community:categories:view','1','1',0,0),
 ('gg_products_view','gg_0','产品管理',1,'community:products:view','1','1',0,0),
 ('gg_product_edit','gg_products_view','维护产品',2,'community:product:manage','1','1',0,0),
 ('gg_groups','gg_0','圈子管理',1,'community:circles:view','1','1',0,0),
 ('gg_topics','gg_0','讨论管理',1,'community:posts:view','1','1',0,0),
 ('gg_events','gg_0','测试活动',1,'community:activities:view','1','1',0,0),
 ('gg_entries','gg_0','参与名单',1,'community:signups:view','1','1',0,0),
 ('gg_issues','gg_0','反馈管理',1,'community:issues:view','1','1',0,0),
 ('gg_export','gg_issues','导出反馈',2,'community:issue:export','1','1',0,0),
 ('gg_system','gg_0','系统配置',1,NULL,'1','1',0,0),
 ('gg_staff_view','gg_system','人员管理',1,'community:staff:view','1','1',0,0),
 ('gg_staff_edit','gg_staff_view','维护人员资料',2,'community:staff:edit','1','1',0,0),
 ('gg_staff_assign','gg_staff_view','分配角色与启停',2,'community:staff:assign','1','1',0,0),
 ('gg_roles_view','gg_system','角色管理',1,'community:roles:view','1','1',0,0),
 ('gg_roles_edit','gg_roles_view','维护角色与授权',2,'community:roles:edit','1','1',0,0),
 ('gg_delegate','gg_system','管理全部社区授权范围',2,'community:access:delegate','1','1',0,0),
 ('gg_site_view','gg_system','站点配置',1,'community:site:view','1','1',0,0),
 ('gg_site_edit','gg_site_view','编辑草稿',2,'community:site:edit','1','1',0,0),
 ('gg_site_preview','gg_site_view','预览',2,'community:site:preview','1','1',0,0),
 ('gg_site_publish','gg_site_view','发布',2,'community:site:publish','1','1',0,0),
 ('gg_site_restore','gg_site_view','回滚',2,'community:site:restore','1','1',0,0);
INSERT IGNORE INTO sys_role_permission(id,role_id,permission_id)
 SELECT CONCAT('r_',r.id,'_',p.id),r.id,p.id FROM sys_role r CROSS JOIN sys_permission p WHERE
 (r.id='gg_staff' AND p.id IN ('gg_0','gg_16')) OR
 (r.id IN ('gg_company','gg_admin') AND p.id IN ('gg_home','gg_topics','gg_events','gg_entries','gg_issues')) OR
 (r.id='gg_admin' AND p.id IN ('gg_people','gg_cats','gg_products_view','gg_product_edit','gg_groups','gg_export')) OR
 (r.id='gg_root' AND p.id IN ('gg_staff_view','gg_staff_edit','gg_staff_assign','gg_roles_view','gg_roles_edit','gg_delegate',
 'gg_site_view','gg_site_edit','gg_site_preview','gg_site_publish','gg_site_restore'));
INSERT IGNORE INTO community_staff(user_id) SELECT user_id FROM sys_user_role WHERE role_id IN ('gg_company','gg_admin');
INSERT INTO sys_user_role(id,user_id,role_id)
 SELECT REPLACE(UUID(),'-',''),s.user_id,'gg_staff' FROM community_staff s
 WHERE NOT EXISTS(SELECT 1 FROM sys_user_role WHERE user_id=s.user_id AND role_id='gg_staff');
-- Only bootstrap once. Replaying a deployment must never restore a revoked role.
INSERT INTO sys_user_role(id,user_id,role_id)
 SELECT REPLACE(UUID(),'-',''),s.user_id,'gg_root' FROM community_staff s JOIN sys_user u ON u.id=s.user_id
 WHERE u.username=COALESCE(@community_admin,'admin_01') AND u.status=1 AND u.del_flag=0 AND s.enabled=1
 AND NOT EXISTS(SELECT 1 FROM community_revision WHERE area='access')
 AND NOT EXISTS(SELECT 1 FROM sys_user_role WHERE user_id=s.user_id AND role_id='gg_root');
INSERT IGNORE INTO community_revision(area) SELECT 'access' WHERE EXISTS(SELECT 1 FROM sys_user_role WHERE role_id='gg_root');
COMMIT;
