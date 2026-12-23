package org.jeecg.modules.community;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static org.jeecg.modules.community.Community.*;

/** Personal records always use the signed-in identity, even for moderators. */
@Service
public class MyRecords {
    private final JdbcTemplate db;
    private final Lists lists;
    MyRecords(JdbcTemplate db, Lists lists){this.db=db;this.lists=lists;}

    private static final String VISIBLE="""
        JOIN community_category c ON c.id=p.category_id AND c.status=1 AND c.del_flag=0
        LEFT JOIN community_circle g ON g.id=p.circle_id
        WHERE p.del_flag=0 AND (p.circle_id IS NULL OR (g.status=1 AND g.del_flag=0 AND EXISTS
          (SELECT 1 FROM community_circle_member m WHERE m.circle_id=p.circle_id AND m.status=1 AND m.user_id=?)))
        """;

    @Transactional(readOnly=true)
    public Object page(String kind, Map<String,String> options){
        if(!kind.equals("interactions")){
            require(Set.of("posts","circles","issues","signups").contains(kind));
            return lists.page(kind, options, Lists.Scope.MINE);
        }
        var q=new Lists.Query(options);
        int size=q.number("size",20,50),page=q.number("page",1,1000000);
        String tab=choice(q.get("tab"),"received","sent","likes","given");
        boolean received=tab.equals("received"),given=tab.equals("given");
        String sql;
        Object[] args;
        if(received || tab.equals("sent")){
            sql="""
                SELECT r.id,r.post_id,r.floor_no,'replies' kind,p.title,LEFT(r.content,140) excerpt,
                    u.realname person,r.create_time happened,r.parent_reply_id
                FROM community_post_reply r JOIN community_post p ON p.id=r.post_id
                JOIN sys_user u ON u.username=r.create_by
                LEFT JOIN community_post_reply parent ON parent.id=r.parent_reply_id AND parent.post_id=p.id AND parent.del_flag=0
                """+VISIBLE+" AND r.del_flag=0 AND "+(received?
                "r.create_by<>? AND IF(r.parent_reply_id IS NULL,p.create_by,parent.create_by)=?":"r.create_by=?");
            args=received?new Object[]{me(),me(),me()}:new Object[]{me(),me()};
        }else{
            // Likes have a composite primary key. The actor is part of the tie breaker.
            sql="""
                SELECT v.target id,p.id post_id,r.floor_no,v.kind,COALESCE(p.title,a.title,h.name) title,
                    LEFT(COALESCE(r.content,p.content,a.test_content,h.description),140) excerpt,
                    u.realname person,v.liked_at happened,v.user_id voter
                FROM community_like v JOIN sys_user u ON u.id=v.user_id
                LEFT JOIN community_post_reply r ON v.kind='replies' AND v.target=r.id AND r.del_flag=0
                LEFT JOIN community_post p ON p.id=IF(v.kind='posts',v.target,r.post_id) AND p.del_flag=0
                LEFT JOIN community_test_activity a ON v.kind='activities' AND a.id=v.target AND a.del_flag=0
                LEFT JOIN community_activity_plan pl ON pl.activity_id=a.id
                LEFT JOIN community_circle h ON v.kind='circles' AND h.id=v.target AND h.status=1 AND h.del_flag=0
                WHERE ((a.id IS NOT NULL AND %s) OR h.id IS NOT NULL OR p.id IN (SELECT p.id FROM community_post p
                """.formatted(ActivityPlan.visible("a"))+VISIBLE+")) AND "+(given?"v.user_id=?":"v.user_id<>? AND COALESCE(r.create_by,p.create_by)=?");
            args=given?new Object[]{me(),actor().getId()}:new Object[]{me(),actor().getId(),me()};
        }
        long total=db.queryForObject("SELECT COUNT(*) FROM ("+sql+") events",Long.class,args);
        long offset=Math.min((long)(page-1)*size,Math.max(0,total-1)/size*size);
        String order=" ORDER BY happened DESC,id DESC"+(received||tab.equals("sent")?"":",kind,voter");
        var items=db.queryForList(sql+order+" LIMIT "+size+" OFFSET "+offset,args);
        items.forEach(r->r.remove("voter"));
        return Map.of("items",items,"total",total,"page",offset/size+1);
    }
}
