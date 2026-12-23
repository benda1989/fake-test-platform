package org.jeecg.modules.community;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import java.util.*;
import static org.jeecg.modules.community.Community.*;

/** The public projection has no path to user data. Personal status is resolved separately. */
@Service
public class ActivityCatalog {
    public record Brief(String id,String title,String status) {}
    public record Page(List<Brief> items,String nextCursor) {}
    public record Detail(String id,String title,String status,String content,String requirement,String arrangement) {}
    public record Candidate(Detail activity,String signupStatus) {}
    private static final RowMapper<Detail> DETAIL = (r,n) -> new Detail(r.getString("id"),r.getString("title"),
        r.getString("status"),r.getString("test_content"),r.getString("requirement"),r.getString("arrangement"));
    private static final String BRIEF = "a.id,a.title,"+ActivityPlan.status("a")+" status";
    private static final String FIELDS = BRIEF+",test_content,requirement,arrangement";
    private static final String OPEN = " FROM community_test_activity a "+ActivityPlan.join("a")+
        " WHERE del_flag=0 AND ("+ActivityPlan.status("a")+"='进行中' OR ("+ActivityPlan.status("a")+"='发布' AND "+ActivityPlan.RECRUITING+")) ";
    private final JdbcTemplate db;

    ActivityCatalog(JdbcTemplate db) { this.db=db; }

    static long id(String value) {
        check(value!=null && value.matches("[1-9][0-9]{0,18}"),"编号无效");
        try { return Long.parseLong(value); }
        catch(NumberFormatException e) { throw new IllegalArgumentException("编号无效"); }
    }

    static String restrictIds(String csv,List<Object> args) {
        if(csv==null)return "";
        String[] ids=csv.split(",",-1);
        check(ids.length<=10,"最多核对 10 个编号");
        for(String value:ids) args.add(id(value));
        return " AND id IN ("+String.join(",",Collections.nCopies(ids.length,"?"))+") ";
    }

    Page open(String keyword,int limit,String cursor,String ids) {
        check(limit>=1 && limit<=10,"每次最多读取 10 条");
        String query=keyword==null?"":text(keyword,100);
        long before=cursor==null?0:id(cursor);
        var args=new ArrayList<Object>();
        String filter=restrictIds(ids,args);
        args.addAll(List.of(query,before,before,limit+1));
        var rows=db.query("SELECT "+BRIEF+OPEN+filter+
            "AND LOCATE(?,title)>0 AND (?=0 OR id<?) ORDER BY id DESC LIMIT ?",
            (r,n)->new Brief(r.getString("id"),r.getString("title"),r.getString("status")),args.toArray());
        boolean more=rows.size()>limit;
        if(more) rows.remove(limit);
        return new Page(rows,more?rows.get(limit-1).id():null);
    }

    Optional<Detail> detail(long id,boolean lock) {
        return db.query("SELECT "+FIELDS+" FROM community_test_activity a "+ActivityPlan.join("a")+"WHERE a.id=? AND del_flag=0 "+
            "AND "+ActivityPlan.visible("a")+(lock?" FOR UPDATE":""),DETAIL,id).stream().findFirst();
    }

    Map<String,String> mySignups(List<String> ids) {
        require(can("portal:view") && can("ai:chat"));
        check(ids.size()<=10,"每次最多查询 10 个活动");
        Map<String,String> result=new HashMap<>();
        if(ids.isEmpty()) return result;
        var args=new ArrayList<Object>();
        args.add(me());
        ids.forEach(value->args.add(id(value)));
        String places=String.join(",",Collections.nCopies(ids.size(),"?"));
        db.query("SELECT activity_id,participate_status FROM community_signup WHERE user_id=? AND activity_id IN ("+places+")",
            row->{ result.put(row.getString(1),row.getString(2)); },args.toArray());
        return result;
    }
}
