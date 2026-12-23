package org.jeecg.modules.community;

import java.util.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static org.jeecg.modules.community.Community.*;

@Service
public class Administration {
    private final JdbcTemplate db;
    private static final ObjectMapper JSON=new ObjectMapper().findAndRegisterModules();
    Administration(JdbcTemplate db){this.db=db;}
    static String json(Object data){
        try{return JSON.writeValueAsString(data);}catch(Exception e){throw new IllegalArgumentException("数据格式有误");}
    }
    static String uuid(){return UUID.randomUUID().toString().replace("-","");}
    static int revision(JdbcTemplate db,String area,boolean lock){
        return db.queryForObject("SELECT version FROM community_revision WHERE area=?"+(lock?" FOR UPDATE":""),Integer.class,area);
    }
    static void record(JdbcTemplate db,String area,String target,Object before,Object after){
        db.update("INSERT INTO community_audit(area,target,operator_id,previous_value,next_value) VALUES(?,?,?,?,?)",
            area,target,actor().getId(),json(before),json(after));
        db.update("UPDATE community_revision SET version=version+1 WHERE area=?",area.equals("site")?"site":"access");
    }
    private static String area(String area){return choice(area,"staff","roles");}
    private List<String> rights(String id){
        return db.queryForList("""
            SELECT SUBSTRING(p.perms,11) FROM sys_permission p JOIN sys_role_permission rp ON rp.permission_id=p.id
            WHERE rp.role_id=? AND p.perms LIKE 'community:%' AND p.del_flag=0 AND p.status='1'
            ORDER BY p.perms
            """,String.class,id);
    }
    private List<String> assigned(String id){
        return db.queryForList("SELECT DISTINCT role_id FROM sys_user_role JOIN community_role USING(role_id) WHERE user_id=? ORDER BY role_id",String.class,id);
    }
    private Map<String,Object> person(String id){
        var row=db.queryForMap("""
            SELECT u.id,u.realname name,a.login_name login,s.enabled,
                (SELECT version FROM community_picture WHERE kind='avatar' AND target=u.id) avatar
            FROM community_staff s JOIN sys_user u ON u.id=s.user_id
            JOIN community_account a ON a.user_id=s.user_id WHERE u.id=?
            """,id);
        row.put("roles",assigned(id));
        row.put("rights",Access.live(db,id));
        return row;
    }
    private Map<String,Object> role(String id){
        var row=db.queryForMap("""
            SELECT r.id,r.role_code code,r.role_name name,r.description,c.enabled,c.builtin,
            (SELECT COUNT(*) FROM sys_user_role WHERE role_id=r.id) members
            FROM community_role c JOIN sys_role r ON r.id=c.role_id WHERE r.id=?
            """,id);
        row.put("rights",rights(id));
        row.put("scope",ScopeManagement.get(db,id));
        return row;
    }
    private boolean inScope(String id){
        return can("access:delegate") || !rights(id).contains("issues:view") && rights(id).stream().allMatch(Community::can);
    }
    @Transactional(readOnly=true)
    public Object list(String area,Map<String,String> query){
        require(can(area(area)+":view"));
        int version=revision(db,"access",false);
        var q=new Lists.Query(query);
        var out=new LinkedHashMap<String,Object>();
        boolean staff=area.equals("staff");
        var roles=new ArrayList<Map<String,Object>>();
        if(!staff||can("staff:assign")){
            for(String id:db.queryForList("SELECT role_id FROM community_role ORDER BY builtin DESC,role_id",String.class)){
                var r=role(id);
                r.put("allowed",inScope(id));
                roles.add(r);
            }
        }else roles.addAll(db.queryForList("SELECT id,role_name name FROM sys_role JOIN community_role ON role_id=id"));
        out.put("roles",roles);
        if(!staff||can("staff:assign"))ScopeManagement.catalog(db,out);
        out.put("version",version);
        out.put("mine",assigned(actor().getId()));
        out.put("pages",Access.PAGES);
        var labels=new LinkedHashMap<String,String>();
        db.query("SELECT SUBSTRING(perms,11),name FROM sys_permission WHERE perms LIKE 'community:%' AND del_flag=0",rs->{labels.put(rs.getString(1),rs.getString(2));});
        labels.put("issue:manage","分类与产品关联");
        out.put("labels",labels);
        String id=q.get("id");
        if(staff){
            int page=q.number("page",1,100000),size=q.number("size",20,50);
            check(size==20||size==50,"分页参数无效");
            q.from="community_staff s JOIN sys_user u ON u.id=s.user_id JOIN community_account a ON a.user_id=s.user_id";
            q.search("keyword","u.realname,a.login_name");
            q.eq("enabled","s.enabled");
            if(q.has("role"))q.and("EXISTS(SELECT 1 FROM sys_user_role WHERE user_id=s.user_id AND role_id=?)",q.get("role"));
            String base=" FROM "+q.from+q.where;
            int total=db.queryForObject("SELECT COUNT(*)"+base,Integer.class,q.params.toArray());
            page=Math.min(page,Math.max(1,(total+size-1)/size));
            var ids=db.queryForList("SELECT u.id"+base+" ORDER BY u.create_time DESC,u.id LIMIT "+size+" OFFSET "+(page-1)*size,String.class,q.params.toArray());
            out.put("items",ids.stream().map(this::person).toList());
            out.put("total",total);
            out.put("page",page);
        }
        if(!id.isEmpty()){
            String target=staff?"user_id":"role_id";
            check(!db.queryForList("SELECT 1 FROM "+(staff?"community_staff":"community_role")+" WHERE "+target+"=?",id).isEmpty(),"记录不存在");
            out.put("detail",staff?person(id):role(id));
            if(!staff)out.put("people",db.queryForList("""
                SELECT u.realname name,a.login_name login,
                    (SELECT version FROM community_picture WHERE kind='avatar' AND target=u.id) avatar
                FROM sys_user_role ur JOIN sys_user u ON u.id=ur.user_id
                JOIN community_account a ON a.user_id=u.id WHERE ur.role_id=? ORDER BY u.realname
                """,id));
            out.put("history",db.queryForList("""
                SELECT h.created,u.realname operator_name,h.previous_value,h.next_value FROM community_audit h
                LEFT JOIN sys_user u ON u.id=h.operator_id WHERE h.area=? AND h.target=? ORDER BY h.id DESC
                """,area,id));
        }
        return out;
    }
    public record Edit(int version,String id,String name,String login,String password,String code,
                       String description,Boolean enabled,List<String> roles,List<String> rights,ScopeManagement.Scope scope,Boolean remove){}
    @Transactional
    public Object save(String area,Edit e){
        check(revision(db,"access",true)==e.version,"人员或角色已更新，请刷新后重新核对");
        require(can(area(area)+":view"));
        String id=area.equals("staff")?saveStaff(e):saveRole(e);
        // Serialize all membership and role changes on the same row, including changes to different roles.
        boolean owner=false;
        for(String uid:db.queryForList("""
            SELECT s.user_id FROM community_staff s JOIN sys_user u ON s.user_id=u.id
            JOIN community_account a ON a.user_id=u.id WHERE s.enabled=1 AND u.del_flag=0 AND u.status=1 AND a.blocked=0
            """,String.class)){
            if(Access.live(db,uid).containsAll(List.of("portal:view","staff:assign","staff:edit","roles:edit"))){owner=true;break;}
        }
        check(owner,"必须保留一名可维护人员和角色的有效管理员");
        return Map.of("id",id);
    }
    private String saveStaff(Edit e){
        boolean create=e.id==null;
        String id=create?uuid():text(e.id,32);
        check(!Boolean.TRUE.equals(e.remove),"请停用后台访问");
        List<String> roles=e.roles==null?List.of():new ArrayList<>(new TreeSet<>(e.roles));
        boolean enabled=Boolean.TRUE.equals(e.enabled);
        var known=db.queryForList("SELECT role_id FROM community_role",String.class);
        require(known.containsAll(roles));
        String name=text(e.name,32);
        Map<String,Object> before=null;
        if(create){
            require(can("staff:edit"));
            String login=Accounts.loginName(e.login);
            check(db.queryForList("SELECT id FROM sys_user WHERE username=?",login).isEmpty(),"已有账号请在工作人员列表中编辑，不能导入普通成员或平台账号");
            Accounts.createAccount(db,id,login,name,e.password);
            db.update("INSERT INTO community_staff(user_id) VALUES(?)",id);
            db.update("INSERT INTO sys_user_role(id,user_id,role_id) VALUES(?,?,'gg_staff')",uuid(),id);
        }else{
            require(!db.queryForList("SELECT 1 FROM community_staff WHERE user_id=BINARY ?",id).isEmpty());
            before=person(id);
            if(!name.equals(before.get("name"))){
                require(can("staff:edit"));
                db.update("INSERT INTO community_profile(user_id,revision) VALUES(?,1) ON DUPLICATE KEY UPDATE revision=revision+1",id);
                db.update("UPDATE sys_user SET realname=? WHERE id=?",name,id);
            }
        }
        var old=assigned(id);
        if(!old.equals(roles)||enabled!=(create||Integer.valueOf(1).equals(before.get("enabled")))){
            require(can("staff:assign")&&!id.equals(actor().getId()));
            require(old.stream().allMatch(this::inScope)&&roles.stream().allMatch(this::inScope));
            db.update("UPDATE community_staff SET enabled=? WHERE user_id=?",enabled,id);
            for(String role:old)if(!roles.contains(role))db.update("DELETE FROM sys_user_role WHERE user_id=? AND role_id=?",id,role);
            for(String role:roles)if(!old.contains(role))db.update("INSERT INTO sys_user_role(id,user_id,role_id) VALUES(?,?,?)",uuid(),id,role);
        }
        record(db,"staff",id,before,person(id));
        return id;
    }
    private String saveRole(Edit e){
        require(can("roles:edit"));
        boolean create=e.id==null;
        String id=create?uuid():text(e.id,32);
        Map<String,Object> before=null;
        if(!create){
            require(!db.queryForList("SELECT 1 FROM community_role WHERE role_id=BINARY ? AND builtin=0",id).isEmpty());
            require(inScope(id)&&!assigned(actor().getId()).contains(id));
            before=role(id);
            if(Boolean.TRUE.equals(e.remove)){
                check(db.queryForList("SELECT 1 FROM sys_user_role WHERE role_id=?",id).isEmpty(),"请先解除关联人员");
                db.update("DELETE FROM sys_role_permission WHERE role_id=?",id);
                db.update("DELETE FROM community_role WHERE role_id=?",id);
                db.update("DELETE FROM sys_role WHERE id=?",id);
                record(db,"roles",id,before,null);
                return id;
            }
        }
        String name=text(e.name,48),desc=optional(e.description,240);
        var keys=new TreeSet<>(Objects.requireNonNullElse(e.rights,List.<String>of()));
        var valid=new HashSet<String>();
        Access.PAGES.forEach((page,actions)->{
            valid.add(page+":view");
            if(keys.contains(page+":view"))valid.addAll(actions);
        });
        check(valid.containsAll(keys),"请先勾选操作所属页面");
        require(can("access:delegate")||keys.stream().allMatch(Community::can));
        if(create){
            String code=text(e.code,48);
            check(code.matches("[a-zA-Z][a-zA-Z0-9_-]{1,47}"),"请使用字母开头的角色编码");
            db.update("INSERT INTO sys_role(id,role_code,role_name,description,tenant_id,create_by,create_time) VALUES(?,?,?,?,0,?,NOW())",id,"gg_custom_"+code,name,desc,me());
            db.update("INSERT INTO community_role(role_id) VALUES(?)",id);
        }else db.update("UPDATE sys_role SET role_name=?,description=? WHERE id=?",name,desc,id);
        db.update("UPDATE community_role SET enabled=? WHERE role_id=?",Boolean.TRUE.equals(e.enabled),id);
        db.update("DELETE FROM sys_role_permission WHERE role_id=?",id);
        for(String grant:keys)check(db.update("""
            INSERT INTO sys_role_permission(id,role_id,permission_id)
            SELECT ?,?,id FROM sys_permission WHERE perms=? AND status='1' AND del_flag=0
            """,uuid(),id,"community:"+grant)==1,"菜单权限无效");
        ScopeManagement.save(db,id,e.scope,keys);
        record(db,"roles",id,before,role(id));
        return id;
    }
}
