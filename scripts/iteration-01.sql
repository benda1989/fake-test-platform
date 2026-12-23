-- MySQL 8. Only extend the issue table. Older records and their update times stay intact.
SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE()
  AND table_name='community_issue' AND column_name='next_actor'), 'SELECT 1',
  'ALTER TABLE community_issue ADD next_actor VARCHAR(10),
    ADD product_code VARCHAR(100), ADD product_version VARCHAR(50),
    ADD product_confirmed_by VARCHAR(100), ADD product_confirmed_at DATETIME');
PREPARE upgrade_issue FROM @ddl;
EXECUTE upgrade_issue;
DEALLOCATE PREPARE upgrade_issue;

START TRANSACTION;
INSERT INTO sys_permission(id,parent_id,name,menu_type,perms,perms_type,status,is_route,del_flag)
SELECT id,'gg_0',label,2,permission,'1','1',0,0 FROM (
 SELECT 'gg_follow' id,'本人补充与追问' label,'community:feedback:followup' permission
 UNION ALL SELECT 'gg_correct','反馈状态更正','community:feedback:correct'
) seed WHERE NOT EXISTS(SELECT 1 FROM sys_permission p WHERE p.id=seed.id);

INSERT INTO sys_role_permission(id,role_id,permission_id)
SELECT CONCAT(seed.perm,'_grant'),seed.roleId,seed.perm FROM (
 SELECT 'gg_user' roleId,'gg_follow' perm UNION ALL SELECT 'gg_admin','gg_correct'
) seed WHERE NOT EXISTS(SELECT 1 FROM sys_role_permission rp WHERE rp.role_id=seed.roleId AND rp.permission_id=seed.perm);

-- Seed once so removing a built-in product survives subsequent upgrades.
SET @seed_products=NOT EXISTS(SELECT 1 FROM sys_dict WHERE dict_code='community_product');
INSERT INTO sys_dict(id,dict_name,dict_code,del_flag,create_by,create_time)
SELECT 'gg_products','社区产品','community_product',0,'admin_01',NOW()
WHERE @seed_products;
SET @products=(SELECT id FROM sys_dict WHERE dict_code='community_product');
INSERT INTO sys_dict_item(id,dict_id,item_text,item_value,sort_order,status,create_by,create_time)
SELECT CONCAT('gg_prod_',code),@products,label,code,seq,1,'admin_01',NOW() FROM (
 SELECT 'DASHBOARD' code,'数据看板' label,1 seq UNION ALL SELECT 'MOBILE','移动端',2
 UNION ALL SELECT 'WORKSPACE','工作台',3 UNION ALL SELECT 'WRITING','写作助手',4
) seed WHERE @seed_products;
-- Fail and roll back on ambiguous codes, including disabled items.
CREATE TEMPORARY TABLE check_community_product_codes(code VARCHAR(100) PRIMARY KEY);
INSERT INTO check_community_product_codes SELECT item_value FROM sys_dict_item WHERE dict_id=@products;
DROP TEMPORARY TABLE check_community_product_codes;

UPDATE community_issue SET next_actor=IF(status IN ('已解决','已关闭'),'无需动作','公司'),update_time=update_time
 WHERE next_actor IS NULL;
UPDATE community_issue i JOIN sys_dict_item p ON p.dict_id=@products AND p.item_value=
 CASE TRIM(i.product_ref)
 WHEN '数据看板' THEN 'DASHBOARD' WHEN '数据看板 2.0' THEN 'DASHBOARD'
 WHEN '移动端' THEN 'MOBILE' WHEN '工作台' THEN 'WORKSPACE'
 WHEN '写作助手' THEN 'WRITING' END
 SET i.product_code=p.item_value,i.product_version=IF(TRIM(i.product_ref)='数据看板 2.0','2.0',i.product_version),
 i.update_time=i.update_time
 WHERE i.product_code IS NULL AND i.product_confirmed_at IS NULL;
COMMIT;
