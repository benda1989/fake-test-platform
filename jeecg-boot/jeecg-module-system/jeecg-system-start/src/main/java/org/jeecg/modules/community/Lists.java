package org.jeecg.modules.community;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static org.jeecg.modules.community.Community.*;

/** Scope comes from the caller, never from card JSON. All free text is bound separately. */
@Service
public class Lists {
    enum Scope { GUEST, FRONT, MANAGEMENT, PERSONAL, MINE }
    private final JdbcTemplate db;
    private final Community service;
    public Lists(JdbcTemplate db,Community service){this.db=db;this.service=service;}
    static class Query {
        final Map<String,String> q;
        final List<Object> params=new ArrayList<>();
        String columns="x.*",from,narrow,where=" WHERE 1=1",time="x.create_time",order;
        Query(Map<String,String> q){this.q=q;}
        String get(String name){return q.getOrDefault(name,"").strip();}
        boolean has(String key){return !get(key).isEmpty();}
        boolean yes(String key){return "true".equals(get(key));}
        int number(String name,int fallback,int cap){
            if(!has(name))return fallback;
            int n=Integer.parseInt(get(name));
            check(n>0 && n<=cap,"分页或时间范围无效");
            return n;
        }
        void and(String sql,Object...args){where+=" AND ("+sql+")";Collections.addAll(params,args);}
        void eq(String key,String col){if(has(key))and(col+"=?",get(key));}
        void search(String key,String cols){if(has(key))and("LOCATE(?,CONCAT_WS(' ',"+cols+"))>0",get(key));}
    }
    private static final String REGISTRATIONS="(SELECT COUNT(*) FROM community_signup s WHERE s.activity_id=x.id)";
    private static final String WAITING="""
      x.next_actor='公司' AND COALESCE((SELECT action FROM community_feedback_handle f
      WHERE f.issue_id=x.id AND f.del_flag=0 AND action IN ('提交','继续追问','补充信息','公司回复','请求补充')
      ORDER BY f.id DESC LIMIT 1),'提交') IN ('提交','继续追问','补充信息')
      """;
    private static final String PRODUCT="COALESCE(x.product_code,IF(COALESCE(x.product_ref,'')='','未关联','待核对'))";
    private static String tab(String label){
        return switch(label){
            case "待回复" -> WAITING;
            case "等用户补充","待我补充" -> "x.next_actor='用户'";
            case "待处理","处理中","已解决","已关闭" -> "x.status='"+label+"'";
            default -> "1=1";
        };
    }
    private void issues(Query b,boolean admin,Map<String,Object> result){
        b.from="""
          community_issue x LEFT JOIN community_test_activity a ON a.id=x.activity_id
          LEFT JOIN community_category c ON c.id=x.category_id
          LEFT JOIN community_feedback_handle h ON h.id=(SELECT hh.id FROM community_feedback_handle hh FORCE INDEX(issue_id) WHERE hh.issue_id=x.id AND hh.del_flag=0 ORDER BY hh.id DESC LIMIT 1)
          """;
        if(!admin)b.from=b.from.replace("community_test_activity a ON a.id=x.activity_id",
            "(community_test_activity a "+ActivityPlan.join("a")+") ON a.id=x.activity_id AND a.del_flag=0 AND "+ActivityPlan.visible("a"));
        b.columns=(b.has("id")||b.yes("export")?"x.*":"""
            x.id,x.title,x.type,x.create_by,x.create_time,x.status,x.next_actor,x.product_code,x.product_version,
            x.product_ref,x.activity_id,x.category_id,LEFT(x.content,180) content
            """)+",a.title activity,c.name category,h.id last_id,h.action last_action,LEFT(h.reply_content,180) last_reply,h.handle_time updated,("+WAITING+") waiting";
        if(b.has("id")&&!b.yes("export")){
            b.from+=" LEFT JOIN community_contribution cc ON cc.issue_id=x.id ";
            b.columns+=",COALESCE(cc.active,0) helpful,COALESCE(cc.revision,0) honor_version,cc.reason honor_reason";
        }
        if(admin && !b.yes("export")){
            b.from+="""
                LEFT JOIN sys_user submitter ON submitter.username=x.create_by
                LEFT JOIN community_account account ON account.user_id=submitter.id
                """;
            b.columns+=",submitter.realname author,COALESCE(account.login_name,x.create_by) login_name"
                +",(SELECT version FROM community_picture WHERE kind='avatar' AND target=submitter.id) avatar";
        }
        b.and("x.del_flag=0");
        if(!admin)b.and("x.create_by=?",me());
        else {
            FeedbackAccess.restrict(b,"x",b.yes("export")?"issue:export":"issues:view");
            if(b.yes("fallback"))b.and("("+WAITING+" OR x.status='待处理') AND "+FeedbackAccess.uncovered("x"));
        }
        b.eq("type","x.type");if(b.get("category").equals("empty"))b.and("x.category_id IS NULL");else b.eq("category","x.category_id");b.eq("product",PRODUCT);b.eq("activity","x.activity_id");
        if(b.has("keyword")){
            String key=b.get("keyword");
            b.from+="""
                LEFT JOIN community_feedback_handle hit ON hit.id=(SELECT MAX(f.id) FROM community_feedback_handle f
                WHERE f.issue_id=x.id AND f.del_flag=0 AND LOCATE(?,f.reply_content)>0)
                """;
            b.params.add(0,key);
            b.columns+=",hit.action hit_action,hit.reply_content hit_content";
            b.and("""
                hit.id IS NOT NULL OR LOCATE(?,CONCAT_WS(' ',CONCAT('#',x.id),x.title,x.content,x.product_ref,x.product_code,
                x.product_version,a.title,c.name,x.type,x.create_by,x.status,
                (SELECT MAX(item_text) FROM sys_dict_item WHERE dict_id='gg_products' AND item_value=x.product_code)))>0
                """,key);
        }
        if(!b.has("id")&&!b.yes("export")&&!b.has("source")){
            var labels=List.of("全部","待回复","待我补充","等用户补充","待处理","处理中","已解决","已关闭");
            String counts=String.join(",",labels.stream().map(l->"COUNT(IF("+tab(l)+",1,NULL)) AS `"+l+"`").toList());
            String base=b.has("keyword")?b.from:"community_issue x";
            result.put("counts",db.queryForMap("SELECT "+counts+" FROM "+base+b.where,b.params.toArray()));
        }
        if(!b.has("keyword"))b.narrow="community_issue x LEFT JOIN community_feedback_handle h ON h.id=(SELECT hh.id FROM community_feedback_handle hh FORCE INDEX(issue_id) WHERE hh.issue_id=x.id AND hh.del_flag=0 ORDER BY hh.id DESC LIMIT 1)";
        b.and(tab(b.get("tab")));
        if(admin&&b.yes("fallback")&&!b.yes("export")&&!b.has("id")){
            result.put("fallbackGroups",db.queryForList("SELECT "+PRODUCT+" product,x.category_id,c.name category,COUNT(*) amount FROM "+
                b.from+b.where+" GROUP BY "+PRODUCT+",x.category_id,c.name ORDER BY amount DESC,product,x.category_id",b.params.toArray()));
        }
        String direction=b.get("sort").startsWith("最早")?" ASC":" DESC";
        b.order=(b.get("sort").endsWith("提交")?"x.create_time":"COALESCE(h.handle_time,x.create_time)"+direction+",COALESCE(h.id,0)")+direction+",x.id"+direction;
    }

    @Transactional(readOnly=true)
    public Map<String,Object> page(String kind,Map<String,String> options,Scope scope){
        Query b=new Query(options);
        boolean mine=scope==Scope.MINE,guest=scope==Scope.GUEST,admin=scope==Scope.MANAGEMENT,personal=scope==Scope.PERSONAL;
        if(admin){
            String page=switch(kind){
                case "replies" -> "posts";
                case "members" -> "circles";
                case "history" -> "issues";
                default -> kind;
            };
            require(Access.PAGES.containsKey(page)&&can(page+":view"));
        }
        if(b.yes("export"))require(admin&&can("issue:export")&&kind.equals("issues"));
        if(guest)require(Set.of("posts","circles","categories","activities").contains(kind));
        String user=guest?"":me(),sort=b.get("sort");
        boolean staff=!guest&&!mine&&!personal&&can("posts:view"),mod=staff&&can("post:moderate");
        boolean detail=b.has("id");
        var result=new LinkedHashMap<String,Object>();
        b.eq("id","x.id");
        String date=switch(kind){
            case "activities" -> "x.publish_time";
            case "signups" -> "x.signup_time";
            case "members" -> "x.join_time";
            default -> "x.create_time";
        };
        if(b.has("from"))b.and(date+">=?",b.get("from"));
        if(b.has("to"))b.and(date+"<DATE_ADD(?,INTERVAL 1 DAY)",b.get("to"));
        if(b.has("createdWithinDays"))b.and("x.create_time>=NOW()-INTERVAL ? DAY",b.number("createdWithinDays",7,365));
        if(admin)b.search("author",kind.equals("signups")?"x.user_id,u.realname":"x.create_by");
        switch(kind) {
            case "posts" -> {
                b.from="""
                  community_post x JOIN community_category c ON c.id=x.category_id LEFT JOIN community_circle g ON g.id=x.circle_id
                  JOIN sys_user u ON u.username=x.create_by
                  """;
                b.columns="x.id,x.category_id,x.title,x.create_time,c.name category,"+
                  (detail?"x.content,x.content_html,x.attachment_ids":"LEFT(x.content,200) content,REGEXP_SUBSTR(x.content_html,'<img [^>]+>') content_html")+
                  ",(SELECT COUNT(*) FROM community_post_reply r WHERE r.post_id=x.id AND r.del_flag=0) comments";
                if(!guest)b.columns+=",x.create_by,x.circle_id,g.name circle,u.realname author";
                b.narrow=b.has("keyword")?b.from:"community_post x";
                b.and("x.del_flag=0");
                var categories=db.queryForList("SELECT id FROM community_category WHERE del_flag=0"+(mod?"":" AND status=1"),Long.class);
                if(categories.isEmpty())b.and("1=0");
                else b.and("x.category_id IN ("+String.join(",",Collections.nCopies(categories.size(),"?"))+")",categories.toArray());
                if(mine)b.and("x.create_by=?",user);
                if(guest)b.and("x.circle_id IS NULL");
                if(!guest && (!staff || "joined".equals(b.get("scope"))||b.has("circles")))b.and("""
                    (x.circle_id IS NULL OR x.circle_id IN
                    (SELECT m.circle_id FROM community_circle_member m JOIN community_circle g ON g.id=m.circle_id
                     WHERE m.user_id=? AND m.status=1 AND g.status=1 AND g.del_flag=0))
                    """,user);
                if(b.has("circles")){
                    var ids=b.get("circles").split(",");
                    check(ids.length<=30,"所选圈子过多");
                    b.and("x.circle_id IN ("+String.join(",",Collections.nCopies(ids.length,"?"))+")",(Object[])ids);
                }
                switch(b.get("scope")){
                    case "public" -> b.and("x.circle_id IS NULL");
                    case "joined","private" -> b.and("x.circle_id IS NOT NULL");
                    case "mine" -> b.and("x.create_by=?",user);
                }
                b.eq("category","x.category_id"); b.eq("circle","x.circle_id");
                if(b.yes("unanswered"))b.and("NOT EXISTS(SELECT 1 FROM community_post_reply r WHERE r.post_id=x.id AND r.del_flag=0)");
                b.search("keyword","x.title,x.content,c.name"+(guest?"":",u.realname,g.name"));
                if(sort.equals("replies"))b.order="comments DESC,x.create_time DESC,x.id DESC";
                if(sort.equals("recent"))b.order="COALESCE((SELECT MAX(r.create_time) FROM community_post_reply r WHERE r.post_id=x.id AND r.del_flag=0),x.create_time) DESC,x.id DESC";
            }
            case "replies" -> {
                long post=Long.parseLong(b.get("post"));
                service.visible(post);
                b.from="""
                    community_post_reply x JOIN sys_user u ON u.username=x.create_by
                    LEFT JOIN community_post_reply parent ON parent.id=x.parent_reply_id AND parent.post_id=x.post_id AND parent.del_flag=0
                    LEFT JOIN sys_user pu ON pu.username=parent.create_by
                    """;
                b.columns="x.*,u.realname author,parent.floor_no parent_floor,LEFT(parent.content,90) parent_text,pu.realname parent_author";
                b.and("x.post_id=? AND x.del_flag=0",post);
                b.order="x.floor_no ASC,x.id ASC";
            }
            case "products" -> {
                require(admin);
                b.from="sys_dict_item x JOIN sys_dict d ON d.id=x.dict_id";
                b.columns="x.id,x.item_text name,x.item_value code,x.description,x.sort_order sort_no,x.status,x.create_by,x.create_time";
                b.and("d.dict_code='community_product' AND d.del_flag=0");
                b.eq("status","x.status");
                b.search("keyword","x.item_text");
                b.order="x.sort_order ASC,x.id ASC";
            }
            case "categories","circles" -> {
                boolean circle=kind.equals("circles");
                b.from=(circle?"community_circle":"community_category")+" x";
                b.columns="x.id,x.name,x.status,x.description"+(guest?"":",x.create_by,x.create_time");
                b.and("x.del_flag=0");
                if(!admin)b.and("x.status=1");
                b.eq("status","x.status");
                if(circle){
                    b.columns+=",x.scene,x.product_tag,(SELECT COUNT(*) FROM community_circle_member m WHERE m.circle_id=x.id AND m.status=1) members";
                    String joined="EXISTS(SELECT 1 FROM community_circle_member m WHERE m.circle_id=x.id AND m.status=1 AND m.user_id=?)";
                    if(!guest){
                        b.columns+=","+joined+" joined";b.params.add(0,user);
                        if(mine)b.and(joined,user);
                        else if(b.has("joined"))b.and((b.yes("joined")?"":"NOT ")+joined,user);
                    }
                    b.search("keyword",admin?"x.name,x.product_tag,x.scene":"x.name");b.search("tag","x.product_tag");b.search("scene","x.scene");
                    if(sort.isEmpty())b.order="x.id ASC";
                    if(sort.equals("members"))b.order="members DESC,x.create_time DESC,x.id DESC";
                }else{
                    b.columns+=",x.sort_no";
                    b.search("keyword","x.name");
                    if(sort.isEmpty())b.order="x.sort_no ASC,x.id ASC";
                }
            }
            case "activities" -> {
                b.from="community_test_activity x"+ActivityPlan.join("x");
                String effective=ActivityPlan.status("x");
                b.columns="x.id,x.title,"+effective+" status,IF(x.status='自动',1,0) automatic,x.publish_time,"+(detail?"x.test_content,x.requirement,x.arrangement,x.content_html,x.requirement_html,x.arrangement_html,x.attachment_ids":"LEFT(x.test_content,200) test_content,x.arrangement");
                b.columns+=ActivityPlan.TIMES+ActivityRoute.COLUMNS;
                b.eq("product","x.product_code");b.eq("activityType","x.activity_type");
                if(admin&&can("access:delegate")){
                    b.columns+=",("+effective+"<>'结束' AND x.status<>'草稿' AND x.feedback_type IS NOT NULL AND "+
                        FeedbackAccess.uncovered("activity")+") needs_staff";
                }
                if(admin&&detail&&can("activity:publish"))b.columns+=",pl.login_url";
                if(!guest){
                    b.from+=" LEFT JOIN community_signup mine_signup ON mine_signup.activity_id=x.id AND mine_signup.user_id=?";
                    b.columns+=",x.create_time,x.create_by,mine_signup.participate_status participation,mine_signup.id signup_id";
                    b.params.add(0,user);
                    if(admin&&can("signups:view"))b.columns+=","+REGISTRATIONS+" registrations";
                }
                b.and("x.del_flag=0");
                if(!admin)b.and(ActivityPlan.visible("x"));
                if(b.yes("feedbackChoices"))b.and(effective+"='进行中' AND "+ActivityPlan.FEEDBACK);
                if(b.yes("available"))b.and(effective+"='发布' AND "+ActivityPlan.RECRUITING);
                if("active".equals(b.get("status")))b.and(effective+" IN ('发布','进行中')");
                else b.eq("status",effective);
                if(b.yes("available")||b.yes("signed")){
                    if(guest||(!can("signup:add")&&b.yes("available")))b.and("1=0");
                    else b.and(b.yes("available")?"mine_signup.id IS NULL":"mine_signup.id IS NOT NULL");
                }
                b.search("keyword","x.title,x.test_content,x.requirement,x.arrangement");
                if(!sort.equals("created"))b.time="COALESCE(x.publish_time,x.create_time)";
                if(admin&&sort.equals("registrations")){
                    require(can("signups:view"));
                    b.order="registrations DESC,x.create_time DESC,x.id DESC";
                }
            }
            case "signups" -> {
                b.from="community_signup x JOIN community_test_activity a ON a.id=x.activity_id JOIN sys_user u ON u.username=x.user_id"+ActivityPlan.join("a");
                b.columns="x.*,a.title,u.realname applicant,a.del_flag withdrawn,"+ActivityPlan.status("a")+" activity_status,IF(a.status='自动',1,0) automatic"+ActivityPlan.TIMES;
                if(admin)b.columns+=",(SELECT login_name FROM community_account WHERE user_id=u.id) login_name";
                if(!admin)b.and("x.user_id=? AND a.del_flag=0 AND "+ActivityPlan.visible("a"),user);
                b.eq("activity","x.activity_id");
                b.search("keyword","a.title,x.participate_status,u.realname,x.user_id");
                if(scope==Scope.FRONT||mine) {
                    // Count across all pages before restricting the selected status.
                    result.put("counts",db.queryForMap("""
                        SELECT COUNT(*) AS 全部,
                          COUNT(IF(x.participate_status='已报名',1,NULL)) AS 已报名,
                          COUNT(IF(x.participate_status='参与中',1,NULL)) AS 参与中,
                          COUNT(IF(x.participate_status='已完成',1,NULL)) AS 已完成
                        """ + " FROM " + b.from + b.where,b.params.toArray()));
                }
                b.eq("status","x.participate_status");
                b.time="x.signup_time";
            }
            case "members" -> {
                require(admin&&can("circle:manage")&&b.has("circle"));
                b.from="community_circle_member x JOIN sys_user u ON u.username=x.user_id LEFT JOIN community_account a ON a.user_id=u.id";
                b.columns="x.id,x.user_id,x.circle_id,x.join_time,u.realname,a.login_name";
                b.and("x.status=1");b.eq("circle","x.circle_id");
                b.search("keyword","u.realname,x.user_id,a.login_name");
                b.time="x.join_time";
            }
            case "issues" -> issues(b,admin,result);
            case "history" -> {
                require(b.has("issue"));
                b.from="community_feedback_handle x JOIN community_issue i ON i.id=x.issue_id";
                if(admin){
                    b.from+=" LEFT JOIN sys_user u ON u.username=x.handler";
                    b.columns+=",u.realname handler_name,(SELECT version FROM community_picture WHERE kind='avatar' AND target=u.id) avatar";
                }
                b.and("i.del_flag=0 AND x.del_flag=0");
                if(!admin)b.and("i.create_by=?",user);else FeedbackAccess.restrict(b,"i","issues:view");
                b.eq("issue","x.issue_id");b.order="x.id DESC";
            }
            default -> throw new IllegalArgumentException("不支持的列表");
        }
        if(!guest && Set.of("posts","replies","members","signups").contains(kind)){
            b.columns+=",(SELECT version FROM community_picture WHERE kind='avatar' AND target=u.id) avatar";
            if(admin&&can("users:view")) b.columns+=",IF(EXISTS(SELECT 1 FROM sys_user_role WHERE user_id=u.id AND role_id='gg_user'),u.id,NULL) author_id";
        }
        if(Set.of("activities","circles","categories","products").contains(kind)){
            b.columns+=",(SELECT version FROM community_picture WHERE kind='"+kind+"' AND target=BINARY CAST(x.id AS CHAR)) logo";
            if(admin)b.columns+=",(SELECT realname FROM sys_user WHERE username=x.create_by) author";
        }
        String dir=sort.equals("oldest")?" ASC":" DESC";
        String chronological=b.time+dir+",x.id"+dir;
        if(b.order==null)b.order=chronological;
        int projected=kind.equals("circles")&&!guest?1:0;
        String count="SELECT COUNT(*) FROM "+(b.narrow==null?b.from:kind.equals("issues")?"community_issue x":b.narrow)+b.where;
        var countArgs=b.params.subList(projected,b.params.size()).toArray();
        // Evaluate the boundary once. Computing NOW(3) inside every aggregate row
        // serializes time zone lookups on the development MySQL server.
        String cutoff=null;
        if(Set.of("posts","replies","activities","circles").contains(kind)){
            cutoff=db.queryForObject("SELECT NOW(3)-INTERVAL 168 HOUR",java.time.LocalDateTime.class)
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS",Locale.ROOT));
            String votes=" FROM community_like v WHERE v.target=x.id AND v.kind='"+kind+"'";
            b.columns+=",(SELECT COUNT(*)"+votes+") likes,(SELECT COUNT(*)"+votes+" AND liked_at>'"+cutoff+"') hot";
            if(!guest){
                b.columns+=",EXISTS(SELECT 1"+votes+" AND user_id=?) liked";
                b.params.add(projected,actor().getId());
            }
            if(sort.equals("hot")||sort.equals("likes"))b.order=(sort.equals("hot")?"hot DESC,":"")+"likes DESC,"+chronological;
        }
        int size=b.number("size",20,kind.equals("issues")&&b.yes("export")&&admin&&can("issue:export")?500:50),page=b.number("page",1,1000000);
        long total;
        if(scope==Scope.PERSONAL)total=size;
        else if(result.get("counts") instanceof Map<?,?> counts) {
            String key=kind.equals("signups")?b.get("status"):b.get("tab");
            if(key.isEmpty() || (kind.equals("issues") && !counts.containsKey(key)))key="全部";
            total=counts.get(key) instanceof Number n?n.longValue():0;
        }
        else total=db.queryForObject(count,Long.class,countArgs);
        int offset=(page-1)*size;
        if(offset>=total)offset=(int)Math.max(0,(total-1)/size*size);
        // Rank narrow records, then hydrate only the requested page. No HTML or attachment
        // columns in the sort buffer. A cursor is rechecked within the current visibility scope.
        String ranked=b.narrow==null?b.from:b.narrow;
        String order=b.order.replace("comments DESC","(SELECT COUNT(*) FROM community_post_reply r WHERE r.post_id=x.id AND r.del_flag=0) DESC")
            .replace("members DESC","(SELECT COUNT(*) FROM community_circle_member m WHERE m.circle_id=x.id AND m.status=1) DESC")
            .replace("registrations DESC",REGISTRATIONS+" DESC");
        if(order.startsWith("hot ")||order.startsWith("likes ")){
            ranked+=" "+"""
                LEFT JOIN (SELECT target,COUNT(*) votes,COUNT(IF(liked_at>NOW(3)-INTERVAL 168 HOUR,1,NULL)) recent_votes
                FROM community_like WHERE kind='"""+kind+"' GROUP BY target) scores ON scores.target=x.id ";
            ranked=ranked.replace("NOW(3)-INTERVAL 168 HOUR","'"+cutoff+"'");
            order=order.replace("hot DESC","COALESCE(scores.recent_votes,0) DESC").replace("likes DESC","COALESCE(scores.votes,0) DESC");
        }
        if(b.has("anchor") || b.has("cursor")){
            boolean locate=b.has("anchor");
            var args=new ArrayList<Object>(Arrays.asList(countArgs));
            args.add(Long.parseLong(b.get(locate?"anchor":"cursor")));
            var ranks=db.queryForList("SELECT pos FROM (SELECT x.id,ROW_NUMBER() OVER(ORDER BY "+order+
              ") pos FROM "+ranked+b.where+") ranked WHERE id=?",Integer.class,args.toArray());
            if(ranks.isEmpty())result.put("missing",true);
            else offset=locate?(ranks.get(0)-1)/size*size:ranks.get(0);
        }
        String limit=" LIMIT "+size+" OFFSET "+offset;
        List<Map<String,Object>> items;
        if(kind.equals("posts")||kind.equals("issues")||kind.equals("replies")){
            var ids=db.queryForList("SELECT x.id FROM "+ranked+b.where+" ORDER BY "+order+limit,Long.class,countArgs);
            if(ids.isEmpty())items=List.of();
            else {
                var args=new ArrayList<Object>();
                if(!guest&&!kind.equals("issues"))args.add(actor().getId());
                if(kind.equals("issues")&&b.has("keyword"))args.add(b.get("keyword"));
                args.addAll(ids);
                items=db.queryForList("SELECT "+b.columns+" FROM "+b.from+" WHERE x.id IN ("+
                  String.join(",",Collections.nCopies(ids.size(),"?"))+")",args.toArray());
                items.sort(Comparator.comparingInt(r->ids.indexOf(((Number)r.get("id")).longValue())));
            }
        }else items=db.queryForList("SELECT "+b.columns+" FROM "+b.from+b.where+" ORDER BY "+b.order+limit,b.params.toArray());
        if(!guest && (kind.equals("replies")||kind.equals("posts")&&detail)) Honors.decorate(db,items);
        if(admin&&kind.equals("issues")&&!b.yes("export"))FeedbackAccess.annotate(db,items);
        result.put("items",items);result.put("total",total);result.put("page",offset/size+1);result.put("size",size);
        if(offset+items.size()<total&&!items.isEmpty())result.put("cursor",items.get(items.size()-1).get("id"));
        return result;
    }
    private Map<String,Object> voteItem(String kind,long id){
        String table=switch(kind){
            case "posts" -> "community_post";
            case "replies" -> "community_post_reply";
            case "circles" -> "community_circle";
            case "activities" -> "community_test_activity";
            default -> throw new IllegalArgumentException("无效对象");
        };
        var item=kind.equals("activities")
            ? service.row("SELECT a.title,"+ActivityPlan.status("a")+" status FROM community_test_activity a"+ActivityPlan.join("a")+" WHERE a.del_flag=0 AND a.id=? FOR UPDATE",id)
            : service.row("SELECT * FROM "+table+" WHERE del_flag=0 AND id=? FOR UPDATE",id);
        if(kind.equals("posts") || kind.equals("replies")){
            long post=kind.equals("posts")?id:((Number)item.get("post_id")).longValue();
            service.visible(post);
            service.row("""
                SELECT p.id FROM community_post p JOIN community_category c ON c.id=p.category_id
                LEFT JOIN community_circle g ON g.id=p.circle_id WHERE p.id=? AND p.del_flag=0 AND c.status=1
                AND (p.circle_id IS NULL OR g.status=1)
                """,post);
        }else require(kind.equals("circles")?item.get("status").equals(1):List.of("发布","待测试","进行中").contains(item.get("status")));
        return item;
    }

    String voteTarget(String kind,long id){
        return Objects.toString(voteItem(kind,id).get(switch(kind) {
            case "circles" -> "name";
            case "replies" -> "content";
            default -> "title";
        }),"");
    }

    @Transactional
    public Map<String,Object> like(String kind,long id,boolean wanted){
        var item=voteItem(kind,id);
        boolean authored=kind.equals("posts")||kind.equals("replies");
        if(authored&&!wanted)
            db.update("""
                INSERT IGNORE INTO community_like_origin(user_id,kind,target,first_at)
                SELECT user_id,kind,target,liked_at FROM community_like WHERE user_id=? AND kind=? AND target=?
                """,actor().getId(),kind,id);
        int changed=db.update(wanted?"INSERT IGNORE INTO community_like(user_id,kind,target) VALUES(?,?,?)":"DELETE FROM community_like WHERE user_id=? AND kind=? AND target=?",actor().getId(),kind,id);
        if(authored&&!wanted&&changed>0) Honors.checkDisplay(db,"u.username=?",item.get("create_by"));
        var result=db.queryForMap("SELECT COUNT(*) likes,COUNT(IF(liked_at>NOW(3)-INTERVAL 168 HOUR,1,NULL)) hot FROM community_like WHERE kind=? AND target=?",kind,id);
        result.put("liked",wanted);
        return result;
    }
}
