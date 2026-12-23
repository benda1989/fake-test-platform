package org.jeecg.modules.community;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static org.jeecg.modules.community.Community.*;
import static org.jeecg.modules.community.Administration.*;

@Service
public class ScopeManagement {
    private final JdbcTemplate db;
    ScopeManagement(JdbcTemplate db){this.db=db;}
    record Part(String mode,List<String> items,String groupId){}
    record Rule(String type,Part category,Part product){}
    record Scope(String mode,Boolean fallback,List<Rule> rules){}
    record Group(int version,String id,String dimension,String name,List<String> items,Boolean remove){}
    private static final String CATEGORIES="SELECT CAST(id AS CHAR CHARACTER SET utf8mb4) COLLATE utf8mb4_unicode_ci item,name,status FROM community_category WHERE del_flag=0";
    private static final String PRODUCTS="""
        SELECT p.item_value item,p.item_text name,p.status FROM sys_dict_item p JOIN sys_dict d ON p.dict_id=d.id
        WHERE d.dict_code='community_product' AND d.del_flag=0
        """;
    private static String source(String dim){
        return choice(dim,"category","product").equals("category")?CATEGORIES:PRODUCTS;
    }
    static String marks(int n){return String.join(",",Collections.nCopies(n,"?"));}
    static void validate(JdbcTemplate db,String dim,List<String> ids,Set<String> old){
        check(ids!=null&&ids.stream().noneMatch(Objects::isNull)&&new HashSet<>(ids).size()==ids.size(),"选项重复或缺失");
        if(ids.isEmpty())return;
        var found=db.queryForList(source(dim)+" HAVING item IN ("+marks(ids.size())+") FOR SHARE",ids.toArray());
        var valid=new HashSet<String>();
        for(var r:found)if(((Number)r.get("status")).intValue()==1||old.contains(r.get("item").toString()))valid.add(r.get("item").toString());
        check(valid.containsAll(ids),"产品或板块已停用或不存在，请重新选择");
    }
    Object options(String dim,String key,int page,boolean all){
        require(can("roles:view")||can("staff:assign")||can("activity:publish"));
        check(page>0&&page<=100000,"页码无效");
        String base=" FROM ("+source(dim)+") t WHERE status=1 AND LOCATE(?,name)>0";
        return Map.of("items",db.queryForList("SELECT item,name"+base+" ORDER BY name,item"+(all?"":" LIMIT 12 OFFSET "+((page-1)*12)),key),
            "total",db.queryForObject("SELECT COUNT(*)"+base,Integer.class,key));
    }
    static void catalog(JdbcTemplate db,Map<String,Object> out){
        var groups=db.queryForList("SELECT * FROM community_scope_group ORDER BY name");
        for(var g:groups){
            g.put("items",members(db,g.get("id").toString()));
            if(can("roles:view"))g.put("affected",db.queryForList("""
                SELECT DISTINCT r.role_id,s.role_name name,u.realname person FROM community_role_issue_rule r
                JOIN sys_role s ON s.id=r.role_id LEFT JOIN sys_user_role ur ON ur.role_id=s.id
                LEFT JOIN sys_user u ON u.id=ur.user_id WHERE r.category_group=? OR r.product_group=?
                """,g.get("id"),g.get("id")));
        }
        out.put("groups",groups);
        for(String d:List.of("product","category")){
            out.put(d+"Names",db.queryForList("SELECT * FROM ("+source(d)+") t WHERE BINARY item IN ("+
                "SELECT item FROM community_rule_item WHERE dimension=? UNION SELECT item FROM community_scope_member m "+
                "JOIN community_scope_group g ON m.group_id=g.id WHERE g.dimension=?)",d,d));
        }
    }
    static List<String> members(JdbcTemplate db,String id){
        return db.queryForList("SELECT item FROM community_scope_member WHERE group_id=? ORDER BY item",String.class,id);
    }
    @Transactional
    public Object group(Group g){
        require(can("roles:edit")&&can("access:delegate"));
        check(revision(db,"access",true)==g.version,"权限已更新，请刷新");
        String d=choice(g.dimension,"product","category"),id=g.id==null?uuid():text(g.id,32);
        String name=text(g.name,50);
        Map<String,Object> before=null;
        List<String> old=List.of();
        if(g.id!=null){
            var existing=db.queryForList("SELECT * FROM community_scope_group WHERE id=? AND dimension=?",id,d);
            check(!existing.isEmpty(),"分组不存在");
            before=existing.get(0);
            old=members(db,id);
            before.put("items",old);
            require(db.queryForList("""
                SELECT 1 FROM community_role_issue_rule r JOIN sys_user_role ur ON r.role_id=ur.role_id
                WHERE ur.user_id=? AND (r.category_group=? OR r.product_group=?)
                """,actor().getId(),id,id).isEmpty());
        }
        if(Boolean.TRUE.equals(g.remove)){
            check(before!=null,"分组不存在");
            check(db.queryForList("SELECT id FROM community_role_issue_rule WHERE product_group=? OR category_group=?",id,id).isEmpty(),"分组已关联角色，请先解除关联");
            db.update("DELETE FROM community_scope_group WHERE id=?",id);
        }else{
            validate(db,d,g.items,new HashSet<>(old));
            if(g.id==null)db.update("INSERT INTO community_scope_group VALUES(?,?,?)",id,d,name);
            else db.update("UPDATE community_scope_group SET name=? WHERE id=?",name,id);
            db.update("DELETE FROM community_scope_member WHERE group_id=?",id);
            db.batchUpdate("INSERT INTO community_scope_member VALUES(?,?)",g.items.stream().map(x->new Object[]{id,x}).toList());
        }
        record(db,"scopeGroup",id,before,Boolean.TRUE.equals(g.remove)?null:g);
        return Map.of("id",id);
    }
    static Part part(JdbcTemplate db,Map<String,Object> row,String d){
        var items=db.queryForList("SELECT item FROM community_rule_item WHERE rule_id=? AND dimension=? ORDER BY item",String.class,row.get("id"),d);
        return new Part((String)row.get(d+"_mode"),items,(String)row.get(d+"_group"));
    }
    static Scope get(JdbcTemplate db,String role){
        var rows=db.queryForList("SELECT * FROM community_issue_scope WHERE role_id=?",role);
        if(rows.isEmpty())return null;
        var rules=db.queryForList("SELECT * FROM community_role_issue_rule WHERE role_id=? ORDER BY id",role).stream()
            .map(r->new Rule((String)r.get("issue_type"),part(db,r,"category"),part(db,r,"product"))).toList();
        return new Scope((String)rows.get(0).get("mode"),((Number)rows.get(0).get("fallback")).intValue()==1,rules);
    }
    static void validatePart(JdbcTemplate db,String d,Part p,Set<String> old){
        check(p!=null,"请配置产品和板块范围");
        switch(choice(p.mode,"any","set","group","empty","pending")){
            case "set" -> {
                check(p.items!=null&&!p.items.isEmpty(),"请至少选择一项");
                validate(db,d,p.items,old);
            }
            case "group" -> check(!db.queryForList("SELECT id FROM community_scope_group WHERE id=? AND dimension=? FOR SHARE",p.groupId,d).isEmpty(),"请选择有效分组");
            case "pending" -> check(d.equals("product"),"板块不支持待核对");
        }
    }
    static void save(JdbcTemplate db,String role,Scope scope,Set<String> keys){
        if(!keys.contains(FeedbackAccess.VIEW)){
            db.update("DELETE FROM community_issue_scope WHERE role_id=?",role);
            return;
        }
        require(can("access:delegate"));
        check(scope!=null,"请先设置反馈范围");
        boolean all=choice(scope.mode,"all","rules").equals("all");
        check(!Boolean.TRUE.equals(scope.fallback)||all&&keys.contains(FeedbackAccess.REPLY),"兜底岗位须能回复全部反馈");
        var old=get(db,role);
        var categories=new HashSet<String>();
        var products=new HashSet<String>();
        if(old!=null)for(var r:old.rules){categories.addAll(r.category.items);products.addAll(r.product.items);}
        db.update("DELETE FROM community_issue_scope WHERE role_id=?",role);
        db.update("INSERT INTO community_issue_scope VALUES(?,?,?)",role,scope.mode,Boolean.TRUE.equals(scope.fallback));
        if(all)return;
        check(scope.rules!=null&&!scope.rules.isEmpty(),"请添加反馈规则");
        for(var r:scope.rules){
            check(r!=null,"无效规则");
            choice(r.type,"any","产品问题","改进建议","测试反馈");
            validatePart(db,"category",r.category,categories);
            validatePart(db,"product",r.product,products);
            check(!("any".equals(r.type)&&"any".equals(r.category.mode)&&"any".equals(r.product.mode)),"请明确选择全部反馈");
            db.update("INSERT INTO community_role_issue_rule(role_id,issue_type,category_mode,product_mode,category_group,product_group) VALUES(?,?,?,?,?,?)",
                role,r.type,r.category.mode,r.product.mode,"group".equals(r.category.mode)?r.category.groupId:null,"group".equals(r.product.mode)?r.product.groupId:null);
            Long id=db.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
            for(String d:List.of("category","product")){
                var p=d.equals("category")?r.category:r.product;
                if("set".equals(p.mode))db.batchUpdate("INSERT INTO community_rule_item VALUES(?,?,?)",p.items.stream().map(x->new Object[]{id,d,x}).toList());
            }
        }
    }
    private String filter(String d,Part p,List<Object> args){
        String col=d.equals("product")?"x.product_code":"CAST(x.category_id AS CHAR)";
        if(p==null||p.mode==null)return "0";
        return switch(p.mode){
            case "any" -> "1";
            case "empty" -> d.equals("product")?"x.product_code IS NULL AND COALESCE(x.product_ref,'')=''":"x.category_id IS NULL";
            case "pending" -> "x.product_code IS NULL AND COALESCE(x.product_ref,'')<>''";
            case "group" -> {
                args.add(p.groupId);
                yield "EXISTS(SELECT 1 FROM community_scope_member m WHERE m.group_id=? AND m.item=BINARY "+col+")";
            }
            case "set" -> {
                if(p.items==null||p.items.isEmpty())yield "0";
                args.addAll(p.items);
                yield col+" IN ("+marks(p.items.size())+")";
            }
            default -> "0";
        };
    }
    Object preview(Scope scope){
        require(can("roles:edit")&&can("access:delegate")&&can("issues:view"));
        var args=new ArrayList<Object>();
        args.add(actor().getId());
        var clauses=new ArrayList<String>();
        if("all".equals(scope.mode))clauses.add("1");
        else if(scope.rules!=null)for(var r:scope.rules){
            boolean any="any".equals(r.type);
            if(!any)args.add(r.type);
            clauses.add("("+(any?"1":"x.type=?")+" AND "+filter("category",r.category,args)+" AND "+filter("product",r.product,args)+")");
        }
        if(clauses.isEmpty())return Map.of("count",0);
        return Map.of("count",db.queryForObject("SELECT COUNT(*) FROM community_issue x WHERE x.del_flag=0 AND "+
            FeedbackAccess.predicate("x","issues:view")+" AND ("+String.join(" OR ",clauses)+")",Long.class,args.toArray()));
    }
    static void unused(JdbcTemplate db,String d,Object item){
        check(db.queryForList("""
            SELECT 1 FROM community_rule_item WHERE dimension=? AND item=?
            UNION ALL SELECT 1 FROM community_scope_member m JOIN community_scope_group g ON g.id=m.group_id
            WHERE g.dimension=? AND m.item=?
            """,d,item.toString(),d,item.toString()).isEmpty(),"已被反馈规则或分组引用，请改为停用");
    }
}
