package org.jeecg.modules.community;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.util.*;
import static org.jeecg.modules.community.Community.*;

/** Only explicit public projections cross the MCP boundary. */
@Service
class CommunityDirectory {
    record Entry(String id,String title,String detail,String label) {}
    record Page(List<Entry> items,String nextCursor) {}
    enum Topic { CIRCLES, CATEGORIES, POSTS, SIGNUPS, ISSUES }
    private final JdbcTemplate db;
    CommunityDirectory(JdbcTemplate db) { this.db=db; }

    Set<String> joinedIds(List<String> ids) {
        require(can("portal:view") && can("ai:chat"));
        check(ids.size()<=10,"最多核对 10 个圈子");
        if(ids.isEmpty()) return Set.of();
        var args=new ArrayList<Object>();
        args.add(me());
        ids.forEach(id->args.add(ActivityCatalog.id(id)));
        String placeholders=String.join(",",Collections.nCopies(ids.size(),"?"));
        return new HashSet<>(db.queryForList("SELECT circle_id FROM community_circle_member WHERE user_id=? "+
            "AND status=1 AND del_flag=0 AND circle_id IN ("+placeholders+")",String.class,args.toArray()));
    }

    Page page(Topic topic,String keyword,int limit,String cursor,String ids) {
        check(limit>=1 && limit<=10,"分页数量无效");
        String term=keyword==null?"":text(keyword,100);
        long before=cursor==null?0:ActivityCatalog.id(cursor);
        var args=new ArrayList<Object>();
        String query=switch(topic) {
            case CIRCLES -> """
                SELECT c.id,c.name title,COALESCE(c.description,'') detail,
                       CONCAT_WS(' · ',c.product_tag,c.scene) label
                FROM community_circle c WHERE c.status=1 AND c.del_flag=0
                """;
            case CATEGORIES -> """
                SELECT id,name title,COALESCE(description,'') detail,'讨论板块' label
                FROM community_category WHERE status=1 AND del_flag=0
                """;
            case POSTS -> """
                SELECT p.id,p.title,LEFT(p.content,160) detail,c.name label FROM community_post p
                JOIN community_category c ON c.id=p.category_id
                WHERE p.circle_id IS NULL AND p.del_flag=0 AND c.status=1 AND c.del_flag=0
                """;
            case SIGNUPS -> {
                require(can("portal:view") && can("ai:chat"));
                args.add(me());
                yield """
                    SELECT s.id,a.title,COALESCE(s.remark,'') detail,s.participate_status label
                    FROM community_signup s JOIN community_test_activity a ON a.id=s.activity_id
                    %s WHERE s.user_id=? AND s.del_flag=0 AND a.del_flag=0 AND %s
                    """.formatted(ActivityPlan.join("a"),ActivityPlan.visible("a"));
            }
            case ISSUES -> {
                require(can("portal:view") && can("ai:chat"));
                args.add(me());
                yield """
                    SELECT i.id,i.title,COALESCE((SELECT CONCAT(h.action,' · ',h.reply_content) FROM community_feedback_handle h
                        WHERE h.issue_id=i.id AND h.del_flag=0 ORDER BY h.id DESC LIMIT 1),'') detail,i.status label
                    FROM community_issue i WHERE i.create_by=? AND i.del_flag=0
                    """;
            }
        };
        String filter=ActivityCatalog.restrictIds(ids,args);
        args.addAll(List.of(term,before,before,limit+1));
        var rows=db.query("SELECT * FROM ("+query+") d WHERE 1=1 "+filter+" AND LOCATE(?,CONCAT_WS(' ',title,detail,label))>0 "+
            "AND (?=0 OR id<?) ORDER BY id DESC LIMIT ?",
            (r,n)->new Entry(r.getString(1),r.getString(2),r.getString(3),r.getString(4)),args.toArray());
        boolean more=rows.size()>limit;
        if(more) rows.remove(limit);
        return new Page(rows,more?rows.get(limit-1).id():null);
    }
}
