package org.jeecg.modules.community;

import java.lang.annotation.*;
import java.util.*;
import org.apache.shiro.authz.annotation.Logical;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.context.request.*;
import org.springframework.web.method.HandlerMethod;
import jakarta.servlet.http.HttpServletRequest;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@interface Grant {
    String[] value();
    Logical logical() default Logical.AND;
}

/** Resolve community grants once per HTTP request. A Shiro session authenticates
 * the principal, but an old permission cache must not outlive a revocation. */
final class Access {
    private static final String KEY=Access.class.getName();
    static final Map<String,List<String>> PAGES=new LinkedHashMap<>();
    static {
        PAGES.put("home",List.of());
        PAGES.put("users",List.of("users:manage"));
        PAGES.put("categories",List.of("category:manage"));
        PAGES.put("products",List.of("product:manage"));
        PAGES.put("circles",List.of("circle:manage"));
        PAGES.put("posts",List.of("reply:add","post:moderate"));
        PAGES.put("activities",List.of("activity:publish","activity:delete","activity:type"));
        PAGES.put("signups",List.of("signup:manage"));
        PAGES.put("issues",List.of("feedback:reply","feedback:append","feedback:correct","issue:manage","issue:export","feedback:honor"));
        PAGES.put("honors",List.of("honors:review","honors:rebuild"));
        PAGES.put("site",List.of("site:edit","site:preview","site:publish","site:restore"));
        PAGES.put("staff",List.of("staff:edit","staff:assign"));
        PAGES.put("roles",List.of("roles:edit"));
    }
    static Set<String> live(JdbcTemplate db,String id){
        var grants=new HashSet<>(db.queryForList("""
            SELECT DISTINCT SUBSTRING(p.perms,11) FROM sys_user_role ur
            JOIN sys_role_permission rp ON rp.role_id=ur.role_id
            JOIN sys_permission p ON p.id=rp.permission_id AND p.status='1' AND p.del_flag=0
            JOIN sys_user u ON u.id=ur.user_id AND u.del_flag=0 AND u.status=1
            LEFT JOIN community_role r ON r.role_id=ur.role_id
            LEFT JOIN community_staff s ON s.user_id=ur.user_id
            WHERE ur.user_id=? AND p.perms LIKE 'community:%'
            AND (ur.role_id IN ('gg_user','gg_staff') OR (s.enabled=1 AND r.enabled=1))
            """,String.class,id));
        PAGES.forEach((page,actions)->{
            if(!grants.contains(page+":view"))for(String action:actions)
                if(!action.equals("reply:add")||!grants.contains("post:add"))grants.remove(action);
        });
        return grants;
    }
    static boolean begin(JdbcTemplate db,HttpServletRequest request,Object handler,String id,Accounts.Session session){
        var grants=live(db,id);
        if(session.blocked())grants.removeIf(action->!action.endsWith(":view"));
        if(session.muted())grants.removeAll(Set.of("post:add","post:edit","reply:add","issue:add","feedback:followup","ai:chat"));
        request.setAttribute(KEY,grants);
        if(!grants.contains("portal:view"))return false;
        if(!(handler instanceof HandlerMethod method))return true;
        var rule=method.getMethodAnnotation(Grant.class);
        if(rule==null)return true;
        var rights=Arrays.stream(rule.value()).map(k->k.substring("community:".length()));
        return rule.logical()==Logical.OR?rights.anyMatch(grants::contains):rights.allMatch(grants::contains);
    }
    static boolean has(String action){
        var context=RequestContextHolder.getRequestAttributes();
        if(context==null)return false;
        return context.getAttribute(KEY,RequestAttributes.SCOPE_REQUEST) instanceof Set<?> set && set.contains(action);
    }
}
