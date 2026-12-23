package org.jeecg.modules.community;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.jeecg.modules.community.Community.*;

/** One matching role must supply view, the action, and a complete matching rule. */
final class FeedbackAccess {
    static final String VIEW="issues:view", REPLY="feedback:reply";
    private static String dimension(String d,String col,String ref) {
        String mode="rr."+d+"_mode";
        return "("+mode+"='any' OR ("+mode+"='empty' AND "+col+" IS NULL"+
            (ref==null?"":" AND COALESCE("+ref+",'')=''")+")"+
            (ref==null?"":" OR ("+mode+"='pending' AND "+col+" IS NULL AND COALESCE("+ref+",'')<>'')")+
            " OR ("+mode+"='set' AND EXISTS(SELECT 1 FROM community_rule_item ri WHERE ri.rule_id=rr.id AND ri.dimension='"+d+"' AND ri.item=BINARY "+col+"))"+
            " OR ("+mode+"='group' AND EXISTS(SELECT 1 FROM community_scope_member gm WHERE gm.group_id=rr."+d+"_group AND gm.item=BINARY "+col+")))";
    }

    // All interpolated identifiers and actions come from server constants.
    private static String roles(String alias,String action,boolean coverage) {
        boolean activity=alias.equals("activity");
        if(activity)alias="x";
        String scope=coverage?" AND ca.blocked=0 AND (ca.muted_until IS NULL OR ca.muted_until<=NOW())":" AND ur.user_id=?";
        return """
            FROM %s (
            SELECT s.role_id,s.mode,s.fallback FROM community_issue_scope s
            JOIN community_role cr ON cr.role_id=s.role_id AND cr.enabled=1
            JOIN sys_user_role ur ON ur.role_id=s.role_id
            JOIN community_staff st ON st.user_id=ur.user_id AND st.enabled=1
            JOIN sys_user su ON su.id=st.user_id AND su.status=1 AND su.del_flag=0
            JOIN community_account ca ON ca.user_id=su.id
            JOIN sys_role_permission ap ON ap.role_id=s.role_id
            JOIN sys_permission pa ON pa.id=ap.permission_id AND pa.status='1' AND pa.del_flag=0
            WHERE pa.perms IN ('community:issues:view','community:%s') %s
            GROUP BY s.role_id,s.mode,s.fallback HAVING COUNT(DISTINCT pa.perms)=%d
            ) sc WHERE (sc.mode='all' OR (sc.mode='rules' AND EXISTS(
                SELECT 1 FROM community_role_issue_rule rr WHERE rr.role_id=sc.role_id
                AND (rr.issue_type='any' OR rr.issue_type=BINARY %s) AND %s AND %s)))
            """.formatted(alias.equals("route")?"(SELECT ? type,? category_id,? product_code,NULL product_ref) route CROSS JOIN":"",
                action,scope,VIEW.equals(action)?1:2,alias+(activity?".feedback_type":".type"),dimension("category","CAST("+alias+".category_id AS CHAR)",null),
                dimension("product",alias+".product_code",activity?"NULL":alias+".product_ref"));
    }
    static String predicate(String alias,String action) {
        return "EXISTS(SELECT 1 "+roles(alias,action,false)+")";
    }
    static String uncovered(String alias) {
        return "NOT EXISTS(SELECT 1 "+roles(alias,REPLY,true)+" AND sc.fallback=0)";
    }
    static List<Map<String,Object>> coverage(JdbcTemplate db,String type,Long category,String code){
        return db.queryForList("SELECT DISTINCT sc.role_id,sc.fallback,(SELECT role_name FROM sys_role WHERE id=sc.role_id) name "+
            roles("route",REPLY,true),type,category,code);
    }
    static void restrict(Lists.Query b,String alias,String action) {
        require(can(action));
        b.and(predicate(alias,action),actor().getId());
    }
    static void verify(JdbcTemplate db,long id,String action) {
        require(can(action));
        require(!db.queryForList("SELECT x.id FROM community_issue x WHERE x.id=? AND x.del_flag=0 AND "+
            predicate("x",action)+" FOR UPDATE",id,actor().getId()).isEmpty());
    }
    static void annotate(JdbcTemplate db,List<Map<String,Object>> items){
        if(items.isEmpty())return;
        var ids=items.stream().map(x->x.get("id")).toList();
        var marks=String.join(",",Collections.nCopies(ids.size(),"?"));
        var actions=new HashMap<Object,List<String>>();
        for(String action:Access.PAGES.get("issues")){
            if(!can(action)) continue;
            var params=new ArrayList<Object>(ids);
            params.add(actor().getId());
            for(Long id:db.queryForList("SELECT x.id FROM community_issue x WHERE x.id IN ("+marks+") AND "+
                predicate("x",action),Long.class,params.toArray()))
                actions.computeIfAbsent(id,k->new ArrayList<>()).add(action);
        }
        items.forEach(x->x.put("allowed",actions.getOrDefault(x.get("id"),List.of())));
    }
    static void lock(JdbcTemplate db,long id){
        require(!db.queryForList("SELECT id FROM community_issue WHERE id=? AND del_flag=0 FOR UPDATE",id).isEmpty());
        verify(db,id,"issue:manage");
    }
    static void audit(JdbcTemplate db,long id,Map<String,Object> before){
        verify(db,id,"issue:manage");
        var after=classification(db,id);
        db.update("INSERT INTO community_audit(area,target,operator_id,previous_value,next_value) VALUES('issue',?,?,?,?)",
            String.valueOf(id),actor().getId(),Administration.json(before),Administration.json(after));
    }
    static Map<String,Object> classification(JdbcTemplate db,long id){
        return db.queryForMap("SELECT category_id,product_code,product_version FROM community_issue WHERE id=? FOR UPDATE",id);
    }
}
