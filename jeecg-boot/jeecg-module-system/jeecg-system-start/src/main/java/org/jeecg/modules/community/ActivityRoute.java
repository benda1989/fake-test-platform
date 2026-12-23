package org.jeecg.modules.community;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.jeecg.modules.community.Community.*;

/** Publication metadata is copied to each new issue. Roles are always resolved live. */
public record ActivityRoute(String productCode,String productVersion,String activityType,Long categoryId,String feedbackType,Boolean acceptFallback) {
    static final String FIELDS="product_code,product_version,activity_type,category_id,feedback_type";
    static final String COLUMNS="""
        ,x.product_code,x.product_version,x.activity_type,x.category_id,x.feedback_type,x.legacy_route,x.route_locked,
        (SELECT name FROM community_activity_type WHERE id=x.activity_type) activity_type_name,
        (SELECT name FROM community_category WHERE id=x.category_id) category_name,
        (SELECT item_text FROM sys_dict_item p JOIN sys_dict d ON d.id=p.dict_id
         WHERE d.dict_code='community_product' AND d.del_flag=0 AND p.item_value=x.product_code LIMIT 1) product_name
        """;
    static ActivityRoute from(Map<String,Object> r,boolean accepted){
        return new ActivityRoute((String)r.get("product_code"),(String)r.get("product_version"),(String)r.get("activity_type"),
            r.get("category_id")==null?null:((Number)r.get("category_id")).longValue(),(String)r.get("feedback_type"),accepted);
    }
    public ActivityRoute {
        productCode=optional(productCode,100);
        productVersion=optional(productVersion,50);
        activityType=optional(activityType,32);
        if(feedbackType!=null&&!feedbackType.isBlank())choice(feedbackType,"产品问题","改进建议","测试反馈");
        else feedbackType=null;
    }
    boolean complete(){return productCode!=null&&activityType!=null&&categoryId!=null&&feedbackType!=null;}
    private void validate(JdbcTemplate db){
        if(productCode!=null)ScopeManagement.validate(db,"product",List.of(productCode),Set.of());
        if(categoryId!=null)ScopeManagement.validate(db,"category",List.of(categoryId.toString()),Set.of());
        if(activityType!=null)check(!db.queryForList("SELECT id FROM community_activity_type WHERE id=? AND enabled=1 FOR SHARE",activityType).isEmpty(),"请选择启用的活动类型");
    }
    Map<String,Object> preview(JdbcTemplate db){
        check(complete(),"请补齐关联产品、活动类型、反馈板块和反馈类型");
        validate(db);
        var roles=FeedbackAccess.coverage(db,feedbackType,categoryId,productCode);
        boolean dedicated=roles.stream().anyMatch(r->((Number)r.get("fallback")).intValue()==0);
        return Map.of("state",roles.isEmpty()?"none":dedicated?"ready":"fallback",
            "roles",can("access:delegate")?roles.stream().map(r->r.get("name")).toList():List.of());
    }
    static Map<String,Object> lock(JdbcTemplate db,long id){
        var rows=db.queryForList("SELECT "+FIELDS+",status,legacy_route,route_locked FROM community_test_activity WHERE id=? AND del_flag=0 FOR UPDATE",id);
        check(rows.size()==1,"活动不存在");
        return rows.get(0);
    }
    static void save(JdbcTemplate db,long id,Map<String,Object> old,ActivityRoute input,String status){
        boolean legacy=old!=null&&((Number)old.get("legacy_route")).intValue()==1;
        var prev=old==null?new ActivityRoute(null,null,null,null,null,false):from(old,false);
        var next=input==null?prev:input;
        boolean active=!Set.of("草稿","结束").contains(status);
        boolean locked=old!=null&&(((Number)old.get("route_locked")).intValue()==1||
            !db.queryForList("SELECT id FROM community_signup WHERE activity_id=? LIMIT 1",id).isEmpty()||
            !db.queryForList("SELECT id FROM community_issue WHERE activity_id=? LIMIT 1",id).isEmpty());
        boolean changed=!new ActivityRoute(next.productCode,next.productVersion,next.activityType,next.categoryId,next.feedbackType,false).equals(prev);
        check(!locked||!changed||!prev.complete()&&next.complete(),"已有报名或反馈，不能变更活动归属或版本");
        if(legacy&&!changed&&active){
            // Continue an existing manual recruitment round without republishing a withdrawn draft.
            var stages=List.of("发布","待测试","进行中");
            int current=stages.indexOf(old.get("status"));
            if(Objects.equals(old.get("status"),status)||(current>=0&&stages.indexOf(status)>current))return;
        }
        if(active){
            var state=next.preview(db).get("state");
            check(!"none".equals(state),"没有可回复的人员，请先保存草稿并联系授权管理员");
            check(!"fallback".equals(state)||Boolean.TRUE.equals(next.acceptFallback),"仅兜底岗位可回复，请确认后发布");
        }else if(changed)next.validate(db);
        db.update("""
            UPDATE community_test_activity SET product_code=?,product_version=?,activity_type=?,category_id=?,
            feedback_type=?,legacy_route=0,route_locked=? WHERE id=?
            """,next.productCode,next.productVersion,next.activityType,next.categoryId,next.feedbackType,locked,id);
    }
    static void guard(JdbcTemplate db,String column,Object value,boolean deleting){
        String sql="SELECT a.id FROM community_test_activity a "+ActivityPlan.join("a")+" WHERE a."+column+"=? AND a.del_flag=0";
        if(!deleting)sql+=" AND a.status<>'草稿' AND "+ActivityPlan.status("a")+"<>'结束'";
        check(db.queryForList(sql+" LIMIT 1 FOR UPDATE",value).isEmpty(),deleting?"已有活动引用，请改为停用":"请先结束或撤下关联活动");
    }
    Issue inherit(Issue i){
        check((i.category()==null||categoryId.equals(i.category()))&&(i.type()==null||feedbackType.equals(i.type()))
            &&(optional(i.productCode(),100)==null||productCode.equals(i.productCode()))
            &&(productVersion==null||optional(i.productVersion(),50)==null||productVersion.equals(i.productVersion())),
            "反馈归属与活动不符，请刷新后重新提交");
        return new Issue(feedbackType,i.title(),i.content(),null,i.activity(),categoryId,i.contentHtml(),i.attachmentIds(),productCode,
            productVersion==null?i.productVersion():productVersion);
    }
}
