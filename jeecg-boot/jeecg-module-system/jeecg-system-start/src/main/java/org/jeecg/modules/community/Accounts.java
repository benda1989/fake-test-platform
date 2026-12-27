package org.jeecg.modules.community;

import jakarta.servlet.http.*;
import org.jeecg.modules.system.entity.SysUser;
import org.jeecg.common.util.PasswordUtil;
import static org.jeecg.modules.community.Administration.uuid;
import org.jeecg.modules.system.service.*;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.handler.MappedInterceptor;
import java.util.*;
import java.time.*;
import static org.jeecg.modules.community.Community.*;
import static org.jeecg.modules.community.AssistantActions.digest;

@Service
public class Accounts implements CommunityLogin {
    final JdbcTemplate db;
    final ISysUserService users;
    Accounts(JdbcTemplate db,ISysUserService users){ this.db=db; this.users=users; }

    static String loginName(String input) {
        String login=text(input,48).toLowerCase(Locale.ROOT);
        check(login.matches("[a-z][a-z0-9_.-]{2,47}"),"账号需以英文字母开头，长度 3 至 48 位，可包含数字、点、下划线和短横线");
        return login;
    }

    static void validatePassword(String password) {
        check(password!=null && password.length()>=8 && password.length()<=64 && password.matches(".*[a-zA-Z].*") && password.matches(".*[0-9].*"),"密码需包含字母和数字，长度 8 至 64 位");
    }

    // Both member and staff creation reserve names in the same namespace as login-name changes.
    static void createAccount(JdbcTemplate db,String id,String login,String name,String password) {
        validatePassword(password);
        String salt=uuid().substring(0,8);
        db.update("INSERT INTO community_alias(login_name,user_id) VALUES(?,?)",login,id);
        db.update("""
            INSERT INTO sys_user(id,username,realname,salt,password,status,del_flag,org_code,user_identity,login_tenant_id,create_time)
            VALUES(?,?,?,?,?,1,0,'A01',1,0,NOW())
            """,id,login,name,salt,PasswordUtil.encrypt(login,password,salt));
        db.update("INSERT INTO sys_user_depart(id,user_id,dep_id) SELECT ?,?,id FROM sys_depart WHERE org_code='A01'",uuid(),id);
        db.update("INSERT INTO community_account(user_id,login_name) VALUES(?,?)",id,login);
    }

    @Transactional
    public String createMember(String username,String password) {
        String login=loginName(username);
        String id=uuid();
        createAccount(db,id,login,login.substring(0,Math.min(login.length(),32)),password);
        int assigned=db.update("""
            INSERT INTO sys_user_role(id,user_id,role_id)
            SELECT ?,?,id FROM sys_role WHERE id='gg_user' AND role_code='role_user'
            """,uuid(),id);
        check(assigned==1,"普通成员角色未配置，请联系管理员");
        return login;
    }

    @Override
    public Identity resolve(String name) {
        var found=db.query("""
            SELECT u.username,a.generation,a.login_name=? AS current_name FROM community_account a
            JOIN sys_user u ON u.id=a.user_id WHERE a.login_name=? OR u.username=?
            """,(r,n)->new Identity(r.getBoolean(3)?r.getString(1):UUID.randomUUID().toString(),r.getInt(2)),name,name,name);
        return found.isEmpty()?new Identity(name,0):found.get(0);
    }

    @Override @Transactional
    public boolean register(String id,Identity identity,String token){
        if(token==null)return false;
        db.update("""
            INSERT IGNORE INTO community_account(user_id,login_name)
            SELECT id,username FROM sys_user WHERE id=? AND EXISTS
              (SELECT 1 FROM sys_user_role WHERE user_id=? AND role_id IN ('gg_user','gg_company','gg_admin','gg_staff'))
            """,id,id);
        var rows=db.queryForList("SELECT generation FROM community_account WHERE user_id=? FOR UPDATE",id);
        if(rows.isEmpty())return true;
        if(!rows.get(0).get("generation").equals(identity.generation()))return false;
        db.update("INSERT IGNORE INTO community_login(digest,user_id,generation) VALUES(?,?,?)",digest(token),id,identity.generation());
        Honors.recordVisit(db,id);
        return true;
    }

    @Bean
    MappedInterceptor communityAccess(){
        return new MappedInterceptor(new String[]{"/community/**"},new String[]{"/community/public","/community/public/**"},new HandlerInterceptor(){
            @Override public boolean preHandle(HttpServletRequest req,HttpServletResponse res,Object handler)throws java.io.IOException {
                if("OPTIONS".equals(req.getMethod()))return true;
                String token=req.getHeader("X-Access-Token");
                var session=token!=null && actor()!=null ? session(actor().getId(),digest(token)) : null;
                if(session!=null){
                    boolean read=Set.of("GET","HEAD").contains(req.getMethod());
                    if((read || !session.blocked()) && Access.begin(db,req,handler,actor().getId(),session))return true;
                    res.setStatus(403);
                    res.setContentType("application/json;charset=UTF-8");
                    String reason=session.blocked()?"账号已被拉黑，仅可查看信息":
                        session.muted()?"暂时禁言至 "+session.until()+" · "+session.reason():"没有该操作权限";
                    res.getWriter().write(com.alibaba.fastjson.JSON.toJSONString(
                        session.blocked()?Map.of("code","ACCOUNT_BLOCKED","message",reason):Map.of("message",reason)));
                    return false;
                }
                res.setStatus(401);
                res.setContentType("application/json;charset=UTF-8");
                res.getWriter().write("{\"code\":401,\"message\":\"社区会话已失效，请重新登录\"}");
                return false;
            }
        });
    }
    record Session(boolean blocked,String until,String reason){
        boolean muted(){return until!=null;}
    }
    private Session session(String id,String hash){
        return db.query("""
          SELECT a.blocked,IF(a.muted_until>NOW(),a.muted_until,NULL),a.mute_reason
          FROM community_login l JOIN community_account a ON a.user_id=l.user_id
          WHERE l.user_id=? AND l.digest=? AND a.generation=l.generation
          """,(r,n)->new Session(r.getBoolean(1),r.getString(2),r.getString(3)),id,hash).stream().findFirst().orElse(null);
    }
    boolean allowed(String id,String hash){
        var session=session(id,hash);
        return session!=null && !session.blocked() && !session.muted();
    }
    void revoke(String id){
        db.update("UPDATE community_account SET generation=generation+1 WHERE user_id=?",id);
        db.update("DELETE FROM community_login WHERE user_id=?",id);
        invalidatePending(id);
    }
    private void invalidatePending(String id){
        db.update("DELETE FROM community_mail WHERE user_id=?",id);
        db.update("UPDATE community_ai_action SET state='invalid',params_json=NULL WHERE user_id=? AND state='pending'",id);
    }
    static void speaking(JdbcTemplate db){
        var rows=db.queryForList("""
            SELECT blocked,muted_until,mute_reason FROM community_account WHERE user_id=? AND
            (blocked=1 OR muted_until>NOW()) FOR SHARE
            """,actor().getId());
        if(!rows.isEmpty() && rows.get(0).get("blocked").equals(1))throw new Denied();
        if(!rows.isEmpty())throw new IllegalArgumentException("暂时禁言至 "+rows.get(0).get("muted_until")+" · "+rows.get(0).get("mute_reason"));
    }
    Map<String,Object> profile(){
        return db.queryForMap("""
            SELECT a.login_name,a.email,a.blocked,a.block_reason,IF(a.muted_until>NOW(),a.muted_until,NULL) muted_until,a.mute_reason,
             d.bio,d.expertise,d.profession,d.city,COALESCE(d.revision,0) profile_revision,
             u.realname,u.id,p.version avatar FROM community_account a JOIN sys_user u ON u.id=a.user_id
             LEFT JOIN community_profile d ON d.user_id=u.id
             LEFT JOIN community_picture p ON p.kind='avatar' AND p.target=u.id WHERE a.user_id=?
            """,actor().getId());
    }
    void verify(String password){
        String id=actor().getId();
        db.queryForMap("SELECT user_id FROM community_account WHERE user_id=? FOR UPDATE",id);
        check(password!=null && !users.isLoginFailOvertimes(me()) && users.verifyLoginPassword(users.getById(id),me(),password),"当前密码错误或尝试过于频繁");
    }
    void change(String id,String password,String confirm){
        validatePassword(password);
        check(password.equals(confirm),"两次输入密码不一致");
        var target=new SysUser();
        target.setId(id);
        target.setUsername(users.getById(id).getUsername());
        target.setPassword(password);
        check(users.changePassword(target).isSuccess(),"密码未更新");
        revoke(id);
    }
    public record Settings(String name,String picture,String login,String password,String next,String confirm,
                           String bio,String expertise,String profession,String city,Integer revision){}
    @Transactional
    public void update(String action,Settings s){
        String id=actor().getId();
        switch(action) {
            case "display" -> {
                db.update("INSERT IGNORE INTO community_profile(user_id) VALUES(?)",id);
                int revision=db.queryForObject("SELECT revision FROM community_profile WHERE user_id=? FOR UPDATE",Integer.class,id);
                speaking(db);
                if(s.revision!=null){
                    if(s.revision!=revision)throw new Community.Conflict();
                    Set<String> fields=new LinkedHashSet<>();
                    for(String value:Objects.toString(s.expertise,"").split("[,，]")){
                        if(!value.isBlank())fields.add(text(value.strip(),20));
                    }
                    check(fields.size()<=5,"专业领域最多 5 项");
                    db.update("UPDATE community_profile SET bio=?,expertise=?,profession=?,city=? WHERE user_id=?",
                        optional(s.bio,500),String.join("，",fields),optional(s.profession,40),optional(s.city,40),id);
                }else check(s.bio==null&&s.expertise==null&&s.city==null&&s.profession==null,"请刷新资料再保存");
                db.update("UPDATE community_profile SET revision=revision+1 WHERE user_id=?",id);
                db.update("UPDATE sys_user SET realname=? WHERE id=?",text(s.name,32),id);
                Pictures.save(db,"avatar",id,s.picture);
            }
            case "login" -> {
                verify(s.password);
                String name=loginName(s.login);
                check(db.queryForList("SELECT id FROM sys_user WHERE username=?",name).isEmpty(),"该账号已被使用");
                db.update("INSERT INTO community_alias VALUES(?,?)",name,id);
                db.update("UPDATE community_account SET login_name=? WHERE user_id=?",name,id);
                revoke(id);
            }
            case "password" -> { verify(s.password); change(id,s.next,s.confirm); }
            default -> throw new IllegalArgumentException("未知设置");
        }
    }
    static final String ORDINARY="""
        FROM sys_user u LEFT JOIN community_account a ON a.user_id=u.id
        LEFT JOIN community_picture v ON v.kind='avatar' AND v.target=u.id
        WHERE u.status=1 AND u.del_flag=0 AND u.id<>?
        AND EXISTS(SELECT 1 FROM sys_user_role WHERE user_id=u.id AND role_id='gg_user')
        AND NOT EXISTS(SELECT 1 FROM sys_user_role WHERE user_id=u.id AND role_id<>'gg_user')
        """;
    static final String STATE="CASE WHEN a.blocked=1 THEN '已拉黑' WHEN a.muted_until>NOW() THEN '禁言中' ELSE '正常' END";
    Object members(String key,String state,String sort,int page,int size,String id){
        require(can("users:view"));
        check(page>0 && page<=100000 && (size==20||size==50),"分页参数无效");
        String where=ORDINARY+" AND LOCATE(?,CONCAT_WS(' ',u.id,COALESCE(a.login_name,u.username),u.realname))>0 AND (?='' OR "+STATE+"=?) AND (?='' OR u.id=?)";
        Object[] args={actor().getId(),key.strip(),state,state,id,id};
        String order="expiry".equals(sort)?"a.muted_until DESC":"u.create_time DESC";
        var rows=db.queryForList("""
           SELECT u.id,COALESCE(a.login_name,u.username) login_name,u.realname,u.create_time,v.version avatar,
           a.muted_until,a.mute_reason,a.block_reason,COALESCE(a.version,0) version,
           """+STATE+" AS state "+where+" ORDER BY "+order+",u.id DESC LIMIT "+size+" OFFSET "+((page-1)*size),args);
        var result=new HashMap<String,Object>();
        result.put("items",rows);
        result.put("total",db.queryForObject("SELECT COUNT(*) "+where,Integer.class,args));
        if(!id.isEmpty() && rows.size()==1){
            result.put("history",db.queryForList("SELECT h.*,u.realname operator_name FROM community_moderation h LEFT JOIN sys_user u ON u.id=h.operator_id WHERE h.user_id=? ORDER BY h.id DESC",id));
            if(can("posts:view"))result.put("topics",db.queryForList("""
              SELECT DISTINCT p.id,p.title FROM community_post p JOIN sys_user u ON u.id=? WHERE p.del_flag=0 AND
              (p.create_by=u.username OR EXISTS (SELECT 1 FROM community_post_reply r WHERE r.post_id=p.id AND r.create_by=u.username AND r.del_flag=0))
              ORDER BY p.id DESC LIMIT 10
              """,id));
        }
        return result;
    }
    public record Decision(String action,String reason,String note,String source,Integer hours,LocalDateTime until,Integer version){}
    @Transactional
    public void moderate(String id,Decision d){
        require(can("users:manage"));
        var user=db.queryForList("SELECT u.username "+ORDINARY+" AND u.id=? FOR UPDATE",String.class,actor().getId(),id);
        require(user.size()==1);
        db.update("INSERT IGNORE INTO community_account(user_id,login_name) VALUES(?,?)",id,user.get(0));
        String state="SELECT version,blocked,muted_until>NOW() muted,CONCAT("+STATE+",COALESCE(CONCAT(' · 禁言至 ',muted_until),'')) label FROM community_account a WHERE user_id=? FOR UPDATE";
        var before=db.queryForMap(state,id);
        check(before.get("version").equals(d.version),"用户状态已变更，请刷新核对");
        String reason=text(d.reason,200);
        boolean blocked=before.get("blocked").equals(1);
        LocalDateTime end=null;
        switch(choice(d.action,"禁言","解除禁言","拉黑","解除拉黑")){
            case "禁言","解除禁言" -> {
                if("禁言".equals(d.action)){
                    var now=db.queryForObject("SELECT NOW()",LocalDateTime.class);
                    end=d.hours!=null && Set.of(1,24,168).contains(d.hours)?now.plusHours(d.hours):d.until;
                    check(end!=null && end.isAfter(now),"截止时间必须晚于现在");
                }else check(before.get("muted") instanceof Number n && n.intValue()==1,"禁言已结束");
                db.update("UPDATE community_account SET muted_until=?,mute_reason=?,version=version+1 WHERE user_id=?",end,end==null?null:reason,id);
            }
            default -> {
                check(blocked=="解除拉黑".equals(d.action),"状态已变更");
                db.update("UPDATE community_account SET blocked=?,block_reason=?,version=version+1 WHERE user_id=?",!blocked,blocked?null:reason,id);
                if(!blocked)invalidatePending(id);
            }
        }
        db.update("""
            INSERT INTO community_moderation(user_id,operator_id,operation,reason,note,source,previous_state,next_state,expires)
            VALUES(?,?,?,?,?,?,?,?,?)
            """,id,actor().getId(),d.action,reason,optional(d.note,500),optional(d.source,80),before.get("label"),db.queryForMap(state,id).get("label"),end);
    }
}
