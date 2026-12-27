package org.jeecg.modules.community;

import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static org.jeecg.modules.community.Community.*;

/** Rebuildable projection. Only source records and review decisions determine eligibility. */
@Service
public class Honors {
    private final JdbcTemplate db;
    Honors(JdbcTemplate db){this.db=db;}
    static final ZoneId ZONE=ZoneId.of("Asia/Shanghai");
    static final List<Integer> LEVELS=List.of(0,100,300,800,2000,5000);
    static final List<String> NAMES=List.of("新成员","参与者","分享者","共创者","资深贡献者","社区之星");
    record Rule(String label,int points,int cap){}
    static final Map<String,Rule> RULES=Map.of(
        "post",new Rule("发布主帖",5,10),"reply",new Rule("参与讨论",2,10),
        "like",new Rule("收到赞",1,10),"feedback",new Rule("有效反馈",15,30));
    record Badge(String code,String name,String group,String description,int target){}
    static final List<Badge> BADGES=List.of(
        new Badge("hundred","百赞","社区认可","累计有效获赞",100),
        new Badge("thousand","千赞","社区认可","累计有效获赞",1000),
        new Badge("tenThousand","万赞","社区认可","累计有效获赞",10000),
        new Badge("first","初次分享","内容创作","发布首篇主帖",1),
        new Badge("writer","持续创作","内容创作","不同日期发布主帖",10),
        new Badge("helper","热心解答","社区互助","回复他人公开主帖获不同成员点赞",3),
        new Badge("useful","共创一刻","产品共创","反馈被确认有帮助",1),
        new Badge("tester","测试伙伴","测试参与","不同测试活动中反馈获确认",2));
    record Display(Boolean level,Boolean title,String badge,Integer revision){}
    record Confirmation(Boolean active,String reason,Integer revision){}
    @Transactional
    public void confirm(long id,Confirmation input){confirm(db,id,input);}
    static void confirm(JdbcTemplate db,long id,Confirmation input){
        Accounts.speaking(db);
        FeedbackAccess.verify(db,id,"feedback:honor");
        String author=db.queryForObject("SELECT create_by FROM community_issue WHERE id=? FOR UPDATE",String.class,id);
        require(!me().equals(author));
        String reason=text(input.reason,500);
        check(input.active!=null&&input.revision!=null,"请核对贡献状态");
        var rows=db.queryForList("SELECT revision,active,reason FROM community_contribution WHERE issue_id=? FOR UPDATE",id);
        int version=rows.isEmpty()?0:((Number)rows.get(0).get("revision")).intValue();
        if(version!=input.revision)throw new Conflict();
        check(input.active!=(version>0&&((Number)rows.get(0).get("active")).intValue()==1),"贡献状态未改变");
        db.update("""
            INSERT INTO community_contribution(issue_id,active,reason) VALUES(?,?,?)
            ON DUPLICATE KEY UPDATE active=?,reason=?,revision=revision+1
            """,id,input.active,reason,input.active,reason);
        if(!input.active)checkDisplay(db,"u.username=?",author);
        audit(db,"contribution",String.valueOf(id),rows,input);
    }
    static void audit(JdbcTemplate db,String area,String key,Object before,Object after){
        db.update("INSERT INTO community_audit(area,target,operator_id,previous_value,next_value) VALUES(?,?,?,?,?)",
            area,key,actor().getId(),Administration.json(before),Administration.json(after));
    }

    // Use the author's own circle membership even when a moderator views their display.
    private static final String VISIBLE="""
        JOIN community_category c ON c.id=p.category_id AND c.status=1 AND c.del_flag=0
        WHERE p.del_flag=0 AND (p.circle_id IS NULL OR EXISTS (
          SELECT 1 FROM community_circle g JOIN community_circle_member m ON m.circle_id=g.id
          WHERE g.id=p.circle_id AND g.status=1 AND g.del_flag=0 AND m.status=1 AND m.user_id=u.username))
        AND u.username IN (%s)
        """;
    private static final String SOURCES="""
        WITH content AS (
          SELECT u.username who,u.id uid,p.id post_id,NULL reply_id,p.create_time happened,
            p.circle_id IS NULL public_thread,0 other_author
          FROM community_post p JOIN sys_user u ON u.username=p.create_by
        """+VISIBLE+"""
          UNION ALL
          SELECT u.username,u.id,p.id,r.id,r.create_time,p.circle_id IS NULL,p.create_by<>r.create_by
          FROM community_post_reply r JOIN community_post p ON p.id=r.post_id AND r.del_flag=0
          JOIN sys_user u ON u.username=r.create_by
        """+VISIBLE+"""
        ), events AS (
          SELECT who,IF(reply_id IS NULL,'post','reply') kind,happened,happened participated,
            post_id,reply_id,NULL issue_id,NULL activity_id,NULL voter,NULL helper,
            IF(reply_id IS NULL,CONCAT('p:',post_id),CONCAT('r:',reply_id)) source_key
          FROM content WHERE reply_id IS NULL OR other_author=1
          UNION ALL
          SELECT a.who,'like',COALESCE(o.first_at,v.liked_at),NULL,a.post_id,a.reply_id,NULL,NULL,v.user_id,
            IF(a.public_thread AND a.other_author,v.user_id,NULL),CONCAT('l:',v.kind,':',v.target,':',v.user_id)
          FROM content a JOIN community_like v ON v.kind=IF(a.reply_id IS NULL,'posts','replies')
            AND v.target=COALESCE(a.reply_id,a.post_id) AND v.user_id<>a.uid
          LEFT JOIN community_like_origin o ON o.kind=v.kind AND o.target=v.target AND o.user_id=v.user_id
          UNION ALL
          SELECT i.create_by,'feedback',f.first_at,i.create_time,NULL,NULL,i.id,i.activity_id,NULL,NULL,CONCAT('f:',i.id)
          FROM community_issue i JOIN community_contribution f ON f.issue_id=i.id AND f.active=1
          WHERE i.del_flag=0 AND i.create_by IN (%s)
        )
        SELECT e.* FROM events e LEFT JOIN community_honor_review v ON v.source_key=e.source_key
        WHERE COALESCE(v.excluded,0)=0 AND e.happened IS NOT NULL
        ORDER BY e.happened,e.source_key
        """;
    static void recordVisit(JdbcTemplate db,String uid){
        db.update("INSERT IGNORE INTO community_visit_day(user_id,day_key) VALUES(?,?)",uid,LocalDate.now(ZONE));
    }
    record Bucket(LocalDate date,String kind){}
    record Event(LocalDate date,String kind,Long post,Long reply,Long issue,int points,String note,LocalDate participated){}
    static final class Score {
        final LocalDate today;
        Score(LocalDate today){this.today=today;}
        final Map<String,LocalDate> earned=new HashMap<>();
        final Map<Bucket,Integer> days=new HashMap<>();
        final Set<LocalDate> active=new TreeSet<>(), visits=new TreeSet<>(), published=new HashSet<>();
        final Set<String> threads=new HashSet<>(), helpers=new HashSet<>();
        final Set<Long> activities=new HashSet<>();
        final List<Event> events=new ArrayList<>();
        int postLikes,replyLikes,confirmed,xp;
        void add(String kind,LocalDate day,LocalDate participated,Long post,Long reply,Long issue,Long activity,String helper,boolean detail){
            if(participated!=null&&!participated.isBefore(today.minusDays(29))&&!participated.isAfter(today))active.add(participated);
            boolean duplicate=false;
            switch(kind){
                case "post" -> published.add(day);
                case "reply" -> duplicate=!threads.add(day+":"+post);
                case "feedback" -> {confirmed++;if(activity!=null)activities.add(activity);}
                case "like" -> {if(reply==null)postLikes++;else replyLikes++;if(helper!=null)helpers.add(helper);}
            }
            for(Badge b:BADGES)if(progress(b)==b.target)earned.putIfAbsent(b.code,day);
            Rule rule=RULES.get(kind);
            Bucket key=new Bucket(day,kind);
            int points=duplicate?0:Math.min(rule.points,rule.cap-days.getOrDefault(key,0));
            days.merge(key,points,Integer::sum);
            xp+=points;
            if(detail)events.add(new Event(day,kind,post,reply,issue,points,duplicate?"同日同帖已计分":points==0?"当日该项已达上限":"",participated));
        }
        int level(){return (int)LEVELS.stream().filter(x->x<=xp).count();}
        String title(){int n=active.size();return n>=22?"社区勤耕者":n>=15?"社区常客":n>=7?"社区活跃者":"";}
        int progress(Badge b){
            return switch(b.code){
                case "first","writer" -> published.size();
                case "helper" -> helpers.size();
                case "useful" -> confirmed;
                case "tester" -> activities.size();
                default -> postLikes+replyLikes;
            };
        }
        String badge(String code){
            for(var b:BADGES)if(b.code.equals(code)&&progress(b)>=b.target)return b.name;
            return "";
        }
    }
    private static Map<String,Score> scores(JdbcTemplate db,Collection<String> names,boolean detail){
        Map<String,Score> result=new HashMap<>();
        if(names.isEmpty())return result;
        LocalDate today=LocalDate.now(ZONE);
        names.forEach(n->result.put(n,new Score(today)));
        String marks=String.join(",",Collections.nCopies(names.size(),"?"));
        var args=new ArrayList<String>();
        for(int i=0;i<3;i++)args.addAll(names);
        db.query(SOURCES.formatted(marks,marks,marks),rs->{
            var date=rs.getDate("participated");
            result.get(rs.getString("who")).add(rs.getString("kind"),rs.getDate("happened").toLocalDate(),
                date==null?null:date.toLocalDate(),rs.getObject("post_id",Long.class),rs.getObject("reply_id",Long.class),
                rs.getObject("issue_id",Long.class),rs.getObject("activity_id",Long.class),rs.getString("helper"),detail);
        },args.toArray());
        var visitArgs=new ArrayList<Object>(names);
        visitArgs.add(today.minusDays(29));
        visitArgs.add(today);
        db.query("""
            SELECT u.username,v.day_key FROM sys_user u JOIN community_visit_day v ON v.user_id=u.id
            WHERE u.username IN (%s) AND v.day_key BETWEEN ? AND ?
            """.formatted(marks),rs->{
            Score score=result.get(rs.getString("username"));
            LocalDate day=rs.getDate("day_key").toLocalDate();
            score.active.add(day);
            if(detail)score.visits.add(day);
        },visitArgs.toArray());
        return result;
    }
    // Withdraw display consent for a lapsed award even if the owner hasn't visited their profile.
    static void checkDisplay(JdbcTemplate db,String condition,Object... args){
        var rows=db.queryForList("""
            SELECT u.username,h.user_id,h.badge,h.show_title FROM community_honor h
            JOIN sys_user u ON u.id=h.user_id WHERE (h.badge<>'' OR h.show_title=1) AND
            """+condition+" ORDER BY h.user_id FOR UPDATE",args);
        if(rows.isEmpty())return;
        var scores=scores(db,rows.stream().map(r->(String)r.get("username")).toList(),false);
        for(var row:rows){
            var s=scores.get(row.get("username"));
            var badge=(String)row.get("badge");
            boolean clear=!badge.isEmpty()&&s.badge(badge).isEmpty();
            boolean expire=on(row,"show_title")&&s.title().isEmpty();
            if(clear||expire)db.update("UPDATE community_honor SET badge=?,show_title=?,revision=revision+1 WHERE user_id=?",
                clear?"":badge,on(row,"show_title")&&!expire,row.get("user_id"));
        }
    }
    static void contentChanged(JdbcTemplate db,String field,long id){
        check(Set.of("id","category_id","circle_id").contains(field),"无效范围");
        checkDisplay(db,"EXISTS(SELECT 1 FROM community_post p WHERE p."+field+"=? AND (p.create_by=u.username OR EXISTS"+
            "(SELECT 1 FROM community_post_reply r WHERE r.post_id=p.id AND r.create_by=u.username)))",id);
    }
    static void decorate(JdbcTemplate db,List<Map<String,Object>> items){
        if(items.isEmpty())return;
        var names=items.stream().map(x->x.get("create_by")).distinct().toList();
        var settings=new HashMap<String,Map<String,Object>>();
        db.queryForList("""
            SELECT u.username,h.* FROM community_honor h JOIN sys_user u ON u.id=h.user_id
            WHERE (h.show_level=1 OR h.show_title=1 OR h.badge<>'') AND u.username IN (
            """+String.join(",",Collections.nCopies(names.size(),"?"))+")",names.toArray())
            .forEach(r->settings.put((String)r.get("username"),r));
        var scores=scores(db,settings.keySet(),false);
        for(var item:items){
            var config=settings.get(item.get("create_by"));
            if(config==null)continue;
            Score s=scores.get(item.get("create_by"));
            var parts=new ArrayList<String>();
            if(on(config,"show_level"))parts.add("Lv."+s.level());
            if(on(config,"show_title")&&!s.title().isEmpty())parts.add(s.title());
            String badge=s.badge((String)config.get("badge"));
            if(!badge.isEmpty())parts.add("✦ "+badge);
            if(!parts.isEmpty())item.put("honors",String.join(" · ",parts));
        }
    }
    static boolean on(Map<String,Object> row,String key){return ((Number)row.get(key)).intValue()==1;}
    private Map<String,Object> lock(String uid){
        db.update("INSERT IGNORE INTO community_honor(user_id) VALUES(?)",uid);
        return db.queryForMap("SELECT * FROM community_honor WHERE user_id=? FOR UPDATE",uid);
    }
    // Reconcile each changed day's net score, retaining negative adjustments without private content.
    private void reconcile(String uid,Score s,Map<String,Object> pref){
        var diffs=new HashMap<>(s.days);
        db.query("SELECT day_key,kind,points FROM community_honor_day WHERE user_id=?",rs->{
            diffs.merge(new Bucket(rs.getDate(1).toLocalDate(),rs.getString(2)),-rs.getInt(3),Integer::sum);
        },uid);
        var values=new ArrayList<Object[]>();
        var deltas=new ArrayList<Object[]>();
        diffs.forEach((k,d)->{
            if(d==0)return;
            values.add(new Object[]{uid,k.date,k.kind,s.days.getOrDefault(k,0)});
            deltas.add(new Object[]{uid,k.date,k.kind,d});
        });
        if(!values.isEmpty()){
            db.batchUpdate("INSERT INTO community_honor_day VALUES(?,?,?,?) ON DUPLICATE KEY UPDATE points=VALUES(points)",values);
            db.batchUpdate("INSERT INTO community_honor_delta(user_id,day_key,kind,delta) VALUES(?,?,?,?)",deltas);
        }
        String badge=(String)pref.get("badge");
        if(!badge.isEmpty()&&s.badge(badge).isEmpty())badge="";
        boolean title=on(pref,"show_title")&&!s.title().isEmpty();
        if(!badge.equals(pref.get("badge"))||title!=on(pref,"show_title")||((Number)pref.get("xp")).intValue()!=s.xp){
            db.update("UPDATE community_honor SET badge=?,show_title=?,xp=?,revision=revision+1 WHERE user_id=?",badge,title,s.xp,uid);
        }
        if(!s.earned.isEmpty()){
            var achievements=new ArrayList<Object[]>();
            s.earned.forEach((code,date)->achievements.add(new Object[]{uid,code,date}));
            db.batchUpdate("INSERT IGNORE INTO community_achievement VALUES(?,?,?)",achievements);
        }
    }
    @Transactional
    public Object mine(Map<String,String> filters,Display edit){
        String uid=actor().getId();
        var pref=lock(uid);
        boolean summary="true".equals(filters.get("summary"));
        Score s=scores(db,List.of(me()),!summary).get(me());
        if(edit!=null){
            check(edit.level!=null&&edit.title!=null&&edit.badge!=null,"请确认展示设置");
            if(!Objects.equals(edit.revision,pref.get("revision")))throw new Conflict();
            check(!edit.title||!s.title().isEmpty(),"暂未获得活跃称号");
            check(edit.badge.isEmpty()||!s.badge(edit.badge).isEmpty(),"请先获得该勋章");
            db.update("UPDATE community_honor SET show_level=?,show_title=?,badge=?,revision=revision+1 WHERE user_id=?",
                edit.level,edit.title,edit.badge,uid);
            pref=lock(uid);
        }
        reconcile(uid,s,pref);
        var out=new LinkedHashMap<String,Object>();
        out.put("today",s.today.toString());out.put("active",s.active.stream().map(Object::toString).toList());
        out.put("xp",s.xp);out.put("level",s.level());out.put("name",NAMES.get(s.level()-1));
        out.put("levels",LEVELS);out.put("names",NAMES);out.put("title",s.title());
        out.put("postLikes",s.postLikes);out.put("replyLikes",s.replyLikes);
        var saved=lock(uid);
        out.put("display",new Display(on(saved,"show_level"),on(saved,"show_title"),(String)saved.get("badge"),(Integer)saved.get("revision")));
        out.put("worn",s.badge((String)saved.get("badge")));
        if(summary)return out;
        out.put("visits",s.visits.stream().map(Object::toString).toList());
        var earned=new HashMap<String,String>();
        db.query("SELECT code,earned FROM community_achievement WHERE user_id=?",rs->{
            earned.put(rs.getString(1),rs.getString(2));
        },uid);
        out.put("badges",BADGES.stream().map(b->Map.of("rule",b,"progress",s.progress(b),"earned",earned.getOrDefault(b.code,""))).toList());
        out.put("rules",RULES);
        out.put("todayXp",s.days.entrySet().stream().filter(e->e.getKey().date.equals(s.today)).mapToInt(Map.Entry::getValue).sum());
        var q=new Lists.Query(filters);
        String kind=q.get("kind"),day=q.get("day");
        Collections.reverse(s.events);
        var events=s.events.stream().filter(e->(kind.isEmpty()||kind.equals(e.kind))&&
            (day.isEmpty()||day.equals(e.date.toString())||day.equals(Objects.toString(e.participated,"")))).toList();
        int from=Math.min((q.number("page",1,1000000)-1)*20,events.size());
        out.put("total",events.size());out.put("events",events.subList(from,Math.min(from+20,events.size())));
        out.put("adjustments",db.queryForList("SELECT day_key,kind,delta,created FROM community_honor_delta WHERE user_id=? AND delta<0 ORDER BY id DESC LIMIT 20",uid));
        return out;
    }

    // Public content only. No private circle or issue information enters moderation candidates.
    private static final String REVIEW="""
        WITH visible_content AS (
          SELECT p.id post_id,NULL reply_id,p.create_by author,p.create_time created
          FROM community_post p JOIN community_category c ON c.id=p.category_id
          WHERE p.circle_id IS NULL AND p.del_flag=0 AND c.status=1 AND c.del_flag=0
          UNION ALL
          SELECT p.id,r.id,r.create_by,r.create_time
          FROM community_post_reply r JOIN community_post p ON p.id=r.post_id JOIN community_category c ON c.id=p.category_id
          WHERE p.circle_id IS NULL AND p.del_flag=0 AND r.del_flag=0 AND c.status=1 AND c.del_flag=0
        ), candidate AS (
          SELECT IF(reply_id IS NULL,CONCAT('p:',post_id),CONCAT('r:',reply_id)) source_key,
              IF(reply_id IS NULL,'post','reply') kind,post_id,reply_id,author,created,'' voter
          FROM visible_content
          UNION ALL
          SELECT CONCAT('l:',v.kind,':',v.target,':',v.user_id),'like',a.post_id,a.reply_id,a.author,v.liked_at,v.user_id
          FROM visible_content a JOIN community_like v ON v.kind=IF(a.reply_id IS NULL,'posts','replies')
            AND v.target=COALESCE(a.reply_id,a.post_id)
        ), flagged AS (
          SELECT *,COUNT(*) OVER(PARTITION BY kind,author,voter,DATE(created)) frequency FROM candidate
        )
        SELECT f.source_key,f.kind,f.post_id,f.reply_id,f.created,f.frequency,u.realname,
          COALESCE(r.excluded,0) excluded,COALESCE(r.revision,0) revision,r.reason
        FROM flagged f JOIN sys_user u ON u.username=f.author LEFT JOIN community_honor_review r ON r.source_key=f.source_key
        WHERE (r.source_key IS NOT NULL OR f.frequency>=CASE f.kind WHEN 'post' THEN 3 WHEN 'reply' THEN 10 ELSE 5 END)
        """;
    @Transactional(readOnly=true)
    public Object operations(int page){
        require(can("honors:view"));
        check(page>0&&page<=1000000,"页码无效");
        var out=new LinkedHashMap<String,Object>();
        out.put("rules",RULES);out.put("levels",LEVELS);out.put("names",NAMES);out.put("badges",BADGES);
        if(can("honors:review"))
            out.put("items",db.queryForList(REVIEW+" ORDER BY created DESC,f.source_key LIMIT 21 OFFSET "+(page-1)*20));
        return out;
    }
    record Decision(String key,Boolean exclude,String reason,Integer revision){}
    @Transactional
    public void review(Decision d){
        require(can("honors:view")&&can("honors:review"));
        check(d.exclude!=null&&d.revision!=null,"请核对复核状态");
        String reason=text(d.reason,200);
        var rows=db.queryForList(REVIEW+" AND f.source_key=?",d.key);
        check(rows.size()==1,"记录已变化，请刷新");
        var r=rows.get(0);
        check(on(r,"excluded")!=d.exclude,"状态未改变");
        if(d.revision==0)db.update("INSERT INTO community_honor_review VALUES(?,?,?,1)",d.key,d.exclude,reason);
        else if(db.update("UPDATE community_honor_review SET excluded=?,reason=?,revision=revision+1 WHERE source_key=? AND revision=?",
            d.exclude,reason,d.key,d.revision)!=1)throw new Conflict();
        if(d.exclude)contentChanged(db,"id",((Number)r.get("post_id")).longValue());
        audit(db,"honorReview",String.valueOf(r.get("post_id")),r,d);
    }
    record Rebuild(String after,boolean apply){}
    @Transactional
    public Object rebuild(Rebuild batch){
        require(can("honors:view")&&can("honors:rebuild"));
        var users=db.queryForList("""
            SELECT u.id,u.username FROM community_account a JOIN sys_user u ON u.id=a.user_id
            WHERE u.id>? ORDER BY u.id LIMIT 50
            """,Objects.toString(batch.after,""));
        var scores=scores(db,users.stream().map(u->(String)u.get("username")).toList(),false);
        var levels=new TreeMap<Integer,Integer>();
        var badges=new TreeMap<String,Integer>();
        String next="";
        for(var user:users){
            next=(String)user.get("id");
            Score s=scores.get(user.get("username"));
            levels.merge(s.level(),1,Integer::sum);
            for(var b:BADGES)if(s.progress(b)>=b.target)badges.merge(b.name,1,Integer::sum);
            if(batch.apply)reconcile(next,s,lock(next));
        }
        var out=Map.of("levels",levels,"badges",badges,"count",users.size(),"next",users.size()==50?next:"");
        if(batch.apply)audit(db,"honorRebuild","v1",batch,out);
        return out;
    }
}
