package org.jeecg.modules.community;

import org.apache.shiro.SecurityUtils;
import org.jeecg.common.system.vo.LoginUser;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class Community {
    final JdbcTemplate db;
    public JdbcTemplate jdbc() { return db; }

    private final CommunityFiles files;

    Community(JdbcTemplate db, CommunityFiles files) {
        this.db = db;
        this.files = files;
    }

    private long lastId() {
        return db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    static LoginUser actor() { return (LoginUser) SecurityUtils.getSubject().getPrincipal(); }
    static String me() { return actor().getUsername(); }
    static boolean can(String action) { return Access.has(action); }
    static class Denied extends RuntimeException {
        Denied() { super("当前账号没有该操作权限"); }
    }
    static void require(boolean allowed) { if (!allowed) throw new Denied(); }
    static void check(boolean valid, String reason) { if (!valid) throw new IllegalArgumentException(reason); }
    static String text(String input, int limit) {
        check(input != null && !input.isBlank() && input.length() <= limit, "请填写必填内容，最多 " + limit + " 字");
        return input.strip();
    }
    static String optional(String input, int limit) {
        return input == null || input.isBlank() ? null : text(input,limit);
    }
    static String choice(String input, String... options) {
        check(Arrays.asList(options).contains(input), "请选择有效的类型或状态");
        return input;
    }
    Map<String,Object> row(String sql, Object... args) {
        var rows = db.queryForList(sql, args);
        check(rows.size() == 1, "记录不存在或已停用");
        return rows.get(0);
    }
    void changed(int count) { check(count == 1, "记录已变更，请刷新后重试"); }

    // Same predicate for reading discussions, reading replies and adding a reply.
    private static final String VISIBLE = """
        FROM community_post p JOIN community_category c ON c.id=p.category_id
        LEFT JOIN community_circle g ON g.id=p.circle_id
        WHERE p.del_flag=0 AND c.del_flag=0 AND (c.status=1 OR ?)
        AND (p.circle_id IS NULL OR ? OR (g.status=1 AND g.del_flag=0 AND EXISTS
          (SELECT 1 FROM community_circle_member m WHERE m.circle_id=p.circle_id AND m.user_id=? AND m.status=1)))
        """;
    void visible(long id) {
        require(!db.queryForList("SELECT p.id " + VISIBLE + " AND p.id=?",can("post:moderate"),can("posts:view"),me(),id).isEmpty());
    }
    boolean staff() { return can("feedback:reply") || can("feedback:append"); }

    @Transactional(readOnly = true)
    public Map<String,Object> snapshot(boolean legacy) {
        String user = me();
        var data = new LinkedHashMap<String,Object>();
        data.put("username",user);
        data.put("name",actor().getRealname());
        data.put("permissions", db.queryForList("SELECT DISTINCT perms FROM sys_permission WHERE perms LIKE 'community:%' AND status='1' AND del_flag=0",
            String.class).stream().map(p -> p.substring(10)).filter(Community::can).toList());
        data.put("products",products());
        data.put("view",preferences());
        if(!legacy)return data;
        data.put("categories",db.queryForList("SELECT * FROM community_category WHERE del_flag=0 AND (status=1 OR ?) ORDER BY sort_no,id",can("category:manage")));
        data.put("circles",db.queryForList("""
            SELECT c.*, (SELECT count(*) FROM community_circle_member m WHERE m.circle_id=c.id AND m.status=1) AS members,
            (SELECT count(*) FROM community_circle_member m WHERE m.circle_id=c.id AND m.status=1 AND m.user_id=?) AS joined
            FROM community_circle c WHERE c.status=1 OR ? ORDER BY c.id
            """,user,can("circle:manage")));
        if(can("circle:manage")) data.put("members",db.queryForList("SELECT m.id,m.circle_id,m.user_id,m.join_time,u.realname FROM community_circle_member m LEFT JOIN sys_user u ON u.username=m.user_id WHERE m.status=1"));
        Object[] scope = {can("post:moderate"),can("posts:view"),user};
        data.put("posts",db.queryForList("SELECT p.*, c.name AS category, g.name AS circle,u.realname AS author FROM sys_user u JOIN (" +
            "SELECT p.* " + VISIBLE + ") p ON p.create_by=u.username JOIN community_category c ON c.id=p.category_id LEFT JOIN community_circle g ON g.id=p.circle_id ORDER BY p.id DESC",scope));
        data.put("replies",db.queryForList("SELECT r.*,u.realname AS author FROM community_post_reply r JOIN sys_user u ON r.create_by=u.username WHERE r.del_flag=0 AND r.post_id IN (SELECT p.id "+VISIBLE+") ORDER BY r.id",scope));
        data.put("activities",db.queryForList("SELECT a.id,a.title,a.test_content,a.requirement,a.arrangement,a.create_by,a.create_time,a.attachment_ids,a.content_html,a.requirement_html,a.arrangement_html,a.publish_time,"+ActivityPlan.status("a")+" status FROM community_test_activity a"+ActivityPlan.join("a")+" WHERE a.del_flag=0 AND ("+ActivityPlan.visible("a")+" OR ?) ORDER BY a.id DESC",can("activity:publish")));
        data.put("signups",db.queryForList("""
            SELECT s.*,a.title,u.realname AS applicant FROM community_signup s JOIN community_test_activity a ON a.id=s.activity_id
            %s JOIN sys_user u ON u.username=s.user_id WHERE (s.user_id=? AND a.del_flag=0 AND %s OR ?) ORDER BY s.id DESC
            """.formatted(ActivityPlan.join("a"),ActivityPlan.visible("a")),user,can("signup:manage")));
        data.put("issues",db.queryForList("""
            SELECT i.*,a.title AS activity,c.name AS category FROM community_issue i LEFT JOIN community_test_activity a ON a.id=i.activity_id
            LEFT JOIN community_category c ON c.id=i.category_id WHERE i.del_flag=0 AND (i.create_by=? OR %s) ORDER BY i.id DESC
            """.formatted(FeedbackAccess.predicate("i","issues:view")),user,actor().getId()));
        data.put("history",db.queryForList("""
            SELECT h.* FROM community_feedback_handle h JOIN community_issue i ON h.issue_id=i.id
            WHERE i.del_flag=0 AND h.del_flag=0 AND (i.create_by=? OR %s) ORDER BY h.id
            """.formatted(FeedbackAccess.predicate("i","issues:view")),user,actor().getId()));
        return data;
    }

    Map<String,Object> preferences() {
        Map<String,Object> defaults=new LinkedHashMap<>();
        defaults.put("columns",2);
        defaults.put("primary_color","#087C72");
        defaults.put("hero_text","好想法，从一次交流开始");
        defaults.putAll(overrides());
        return defaults;
    }
    Map<String,Object> overrides() {
        Map<String,Object> view = new LinkedHashMap<>();
        db.queryForList("SELECT config_key,config_value FROM community_page_config WHERE scope='用户' AND scope_id=? AND status=1",actor().getId())
            .forEach(r -> view.put(r.get("config_key").toString(),com.alibaba.fastjson.JSON.parse(r.get("config_value").toString())));
        return view;
    }

    public record Category(Long id,String name,String description,int sort,int status,String picture) {}
    public record Circle(Long id,String name,String description,String tag,String scene,int status,String picture) {}
    public record Post(Long id, Long category, Long circle, String title, String content,
                       String contentHtml, List<String> attachmentIds) {}
    public record Reply(Long id, long post, Long parentReplyId, String content, String contentHtml, List<String> attachmentIds) {}
    public record Activity(Long id, String title, String content, String requirement, String arrangement, String status,
                           String contentHtml, String requirementHtml, String arrangementHtml, List<String> attachmentIds,String picture,ActivityPlan plan,ActivityRoute route) {
        // Assistant confirmation supplies the same routing fields as the editor.
        public Activity(Long id, String title, String content, String requirement, String arrangement, String status, ActivityRoute route) {
            this(id, title, content, requirement, arrangement, status, null, null, null, null,null,null,route);
        }
    }
    public record Issue(String type, String title, String content, String product, Long activity, Long category,
                        String contentHtml, List<String> attachmentIds, String productCode, String productVersion) {
        public Issue(String type, String title, String content, String product, Long activity, Long category) {
            this(type, title, content, product, activity, category, null, null, null, null);
        }
    }
    public record Feedback(String status, String remark, String contentHtml, List<String> attachmentIds, Long lastHistoryId, String action, Boolean helpful,Integer honorVersion) {}

    static final int MAX_CATALOG_SORT=999999;

    // The caller locks the ordered rows first. Shift only consecutive occupied positions.
    private void reserveSort(List<Map<String,Object>> rows,Object current,int requested,String update) {
        int next=requested;
        for(var item:rows){
            Object id=item.get("id");
            if(Objects.equals(id,current) || item.get("sort_no")==null)continue;
            int position=((Number)item.get("sort_no")).intValue();
            if(position<requested)continue;
            if(position>next)break;
            check(next<MAX_CATALOG_SORT,"请先腾出一个排序位置");
            db.update(update,++next,me(),id);
        }
    }

    @Transactional
    public void removeCategory(long id){
        row("SELECT id FROM community_category WHERE id=? FOR UPDATE",id);
        ScopeManagement.unused(db,"category",id);
        ActivityRoute.guard(db,"category_id",id,true);
        changed(db.update("DELETE FROM community_category WHERE id=?",id));
    }

    @Transactional
    public void category(Category c) {
        require(can("category:manage"));
        check(c.sort>=1 && c.sort<=MAX_CATALOG_SORT && (c.status==1 || c.status==0),"顺序应为 1 至 999999，状态应为启用或停用");
        String name=text(c.name,50), desc=optional(c.description,200);
        reserveSort(db.queryForList("SELECT id,sort_no FROM community_category ORDER BY sort_no,id FOR UPDATE"),
            c.id,c.sort,"UPDATE community_category SET sort_no=?,update_by=? WHERE id=?");
        if(c.id!=null&&c.status==0)ActivityRoute.guard(db,"category_id",c.id,false);
        if(c.id==null) db.update("INSERT INTO community_category(name,description,sort_no,status,create_by) VALUES(?,?,?,?,?)",name,desc,c.sort,c.status,me());
        else changed(db.update("UPDATE community_category SET name=?,description=?,sort_no=?,status=?,update_by=? WHERE id=? AND del_flag=0",name,desc,c.sort,c.status,me(),c.id));
        if(c.id!=null&&c.status==0) Honors.contentChanged(db,"category_id",c.id);
        Pictures.save(db,"categories",c.id==null?lastId():c.id,c.picture);
    }

    @Transactional
    public void circle(Circle c) {
        require(can("circle:manage"));
        check(c.status==0 || c.status==1,"无效状态");
        String name=text(c.name,50),desc=optional(c.description,200),tag=optional(c.tag,100),scene=optional(c.scene,100);
        if(c.id==null) db.update("INSERT INTO community_circle(name,description,product_tag,scene,status,create_by) VALUES(?,?,?,?,?,?)",name,desc,tag,scene,c.status,me());
        else changed(db.update("UPDATE community_circle SET name=?,description=?,product_tag=?,scene=?,status=?,update_by=? WHERE id=?",name,desc,tag,scene,c.status,me(),c.id));
        if(c.id!=null&&c.status==0) Honors.contentChanged(db,"circle_id",c.id);
        Pictures.save(db,"circles",c.id==null?lastId():c.id,c.picture);
    }

    private static final String ELIGIBLE = """
        FROM sys_user u JOIN sys_user_role ur ON u.id=ur.user_id
        JOIN sys_role r ON r.id=ur.role_id AND r.id='gg_user'
        JOIN sys_role_permission rp ON rp.role_id=r.id JOIN sys_permission p ON p.id=rp.permission_id
        WHERE u.status=1 AND u.del_flag=0 AND p.status='1' AND p.del_flag=0 AND p.perms='community:circle:join'
        """;

    public List<Map<String,Object>> candidates(String keyword, int page,long circle) {
        require(can("circle:manage"));
        check(page>=1 && page<=100000,"页码无效");
        if(circle==0)return db.queryForList("SELECT DISTINCT u.username,u.realname "+ELIGIBLE+
            " AND LOCATE(?,CONCAT_WS(' ',u.username,u.realname))>0 ORDER BY u.username LIMIT 21 OFFSET ?",keyword.strip(),(page-1)*20);
        return db.queryForList("SELECT DISTINCT u.username,u.realname,(SELECT version FROM community_picture WHERE kind='avatar' AND target=u.id) avatar,(SELECT login_name FROM community_account WHERE user_id=u.id) login_name,EXISTS(SELECT 1 FROM community_circle_member WHERE circle_id=? AND user_id=u.username AND status=1) joined " + ELIGIBLE +
            " AND LOCATE(?,CONCAT_WS(' ',u.username,u.realname,(SELECT login_name FROM community_account WHERE user_id=u.id)))>0 ORDER BY u.username LIMIT 21 OFFSET ?",
            circle,keyword.strip(),(page-1)*20);
    }

    @Transactional
    public void membership(long id, boolean join, String user) {
        if(!user.equals(me())) require(can("circle:manage"));
        row("SELECT id FROM community_circle WHERE id=? AND del_flag=0 AND (status=1 OR ?) FOR UPDATE",id,!join);
        if(join) row("SELECT u.id " + ELIGIBLE + " AND BINARY u.username=? FOR SHARE",user);
        if(join) db.update("""
            INSERT INTO community_circle_member(circle_id,user_id,status,join_time,create_by) VALUES(?,?,1,NOW(),?)
            ON DUPLICATE KEY UPDATE join_time=IF(status=0,NOW(),join_time),status=1,quit_time=NULL,update_by=?
            """,id,user,me(),me());
        else changed(db.update("UPDATE community_circle_member SET status=0,quit_time=NOW(),update_by=? WHERE circle_id=? AND user_id=? AND status=1",me(),id,user));
        if(!join) Honors.checkDisplay(db,"u.username=?",user);
    }

    @Transactional
    public void post(Post p) {
        Accounts.speaking(db);
        String title=text(p.title,100);
        var rich = new RichContent(p.attachmentIds);
        var body = rich.read(p.content, p.contentHtml, 5000);
        row("SELECT id FROM community_category WHERE id=? AND status=1",p.category);
        if(p.circle!=null) {
            row("SELECT id FROM community_circle WHERE id=? AND status=1",p.circle);
            if(!can("post:moderate")) require(!db.queryForList("SELECT id FROM community_circle_member WHERE circle_id=? AND user_id=? AND status=1",p.circle,me()).isEmpty());
        }
        if(p.id==null) {
            require(can("post:add"));
            db.update("""
                INSERT INTO community_post(category_id,circle_id,title,content,content_html,attachment_ids,create_by)
                VALUES(?,?,?,?,?,?,?)
                """,p.category,p.circle,title,body.plain(),body.html(),rich.attachmentCsv(),me());
        } else {
            visible(p.id);
            require(db.update("""
                UPDATE community_post SET category_id=?,circle_id=?,title=?,content=?,content_html=?,attachment_ids=?,update_by=?
                WHERE id=? AND del_flag=0 AND (create_by=? OR ?)
                """,p.category,p.circle,title,body.plain(),body.html(),rich.attachmentCsv(),me(),p.id,me(),can("post:moderate"))==1);
        }
        if(p.id!=null) Honors.contentChanged(db,"id",p.id);
        rich.bind(files,"post",p.id==null ? lastId() : p.id);
    }

    @Transactional
    public Map<String,Object> reply(Reply r) {
        Accounts.speaking(db);
        row("SELECT id FROM community_post WHERE id=? AND del_flag=0 FOR UPDATE",r.post);
        visible(r.post);
        var rich = new RichContent(r.attachmentIds);
        var body = rich.read(r.content,r.contentHtml,2000);
        if(r.id==null) {
            require(can("reply:add"));
            if(r.parentReplyId!=null) check(!db.queryForList("SELECT id FROM community_post_reply WHERE id=? AND post_id=? AND del_flag=0 FOR SHARE",r.parentReplyId,r.post).isEmpty(),"原回复已删除或不可用，请重新选择回复对象");
            var floors=db.queryForList("SELECT floor_no FROM community_post_reply WHERE post_id=? ORDER BY floor_no DESC LIMIT 1 FOR UPDATE",Long.class,r.post);
            long floor=floors.isEmpty()?1:floors.get(0)+1;
            db.update("""
                INSERT INTO community_post_reply(post_id,content,content_html,attachment_ids,reply_by_role,create_by,parent_reply_id,floor_no)
                VALUES(?,?,?,?,?,?,?,?)
                """,r.post,body.plain(),body.html(),rich.attachmentCsv(),can("feedback:reply")?"公司回应":"社区成员",me(),r.parentReplyId,floor);
        } else {
            require(can("post:moderate"));
            changed(db.update("""
                UPDATE community_post_reply SET content=?,content_html=?,attachment_ids=?,update_by=?
                WHERE id=? AND post_id=? AND del_flag=0
                """,body.plain(),body.html(),rich.attachmentCsv(),me(),r.id,r.post));
        }
        long id=r.id==null?lastId():r.id;
        rich.bind(files,"reply",id);
        return row("SELECT id,floor_no FROM community_post_reply WHERE id=?",id);
    }

    @Transactional
    public long activity(Activity a) {
        require(can("activity:publish"));
        String title=text(a.title,100);
        var rich = new RichContent(a.attachmentIds);
        var body = rich.read(a.content,a.contentHtml,500);
        var req = rich.read(a.requirement,a.requirementHtml,500);
        var plan = rich.read(a.arrangement,a.arrangementHtml,500);
        String status=choice(a.status==null?"草稿":a.status,"草稿","发布","待测试","进行中","结束","自动");
        check(!status.equals("自动")||(a.plan!=null&&a.plan.enabled()),"自动切换需要完整活动计划");
        var old=a.id==null?null:ActivityRoute.lock(db,a.id);
        if(a.id==null) db.update("""
            INSERT INTO community_test_activity(title,test_content,requirement,arrangement,
                content_html,requirement_html,arrangement_html,attachment_ids,status,publish_time,create_by)
            VALUES(?,?,?,?,?,?,?,?,?,IF(?='草稿',NULL,NOW()),?)
            """,title,body.plain(),req.plain(),plan.plain(),body.html(),req.html(),plan.html(),rich.attachmentCsv(),status,status,me());
        else changed(db.update("""
            UPDATE community_test_activity SET title=?,test_content=?,requirement=?,arrangement=?,
                content_html=?,requirement_html=?,arrangement_html=?,attachment_ids=?,status=?,
                publish_time=IF(?='草稿',NULL,COALESCE(publish_time,NOW())),update_by=? WHERE id=? AND del_flag=0
            """,title,body.plain(),req.plain(),plan.plain(),body.html(),req.html(),plan.html(),rich.attachmentCsv(),status,status,me(),a.id));
        long id=a.id==null ? lastId() : a.id;
        ActivityRoute.save(db,id,old,a.route,status);
        if(a.plan!=null)a.plan.save(db,id);
        Pictures.save(db,"activities",id,a.picture);
        rich.bind(files,"activity",id);
        return id;
    }

    @Transactional
    public void removePost(long id) {
        require(can("post:moderate"));
        changed(db.update("UPDATE community_post SET del_flag=1,update_by=? WHERE id=? AND del_flag=0",me(),id));
        Honors.contentChanged(db,"id",id);
        files.remove("post",id);
    }

    @Transactional
    public void removeReply(long id) {
        require(can("post:moderate"));
        changed(db.update("UPDATE community_post_reply SET del_flag=1,update_by=? WHERE id=? AND del_flag=0",me(),id));
        Honors.checkDisplay(db,"u.username=(SELECT create_by FROM community_post_reply WHERE id=?)",id);
        files.remove("reply",id);
    }

    @Transactional
    public void removeActivity(long id) {
        require(can("activity:delete"));
        changed(db.update("UPDATE community_test_activity SET status='草稿',legacy_route=0,publish_time=NULL,update_by=? WHERE id=? AND del_flag=0",me(),id));
    }

    @Transactional
    public void changeActivityStatus(long id,String value,boolean accepted) {
        require(can("activity:publish"));
        String status=choice(value,"草稿","发布","待测试","进行中","结束","自动");
        var old=ActivityRoute.lock(db,id);
        ActivityRoute.save(db,id,old,ActivityRoute.from(old,accepted),status);
        if(status.equals("自动"))check(!db.queryForList("SELECT 1 FROM community_activity_plan WHERE activity_id=?",id).isEmpty(),"请先设置活动计划");
        changed(db.update("""
            UPDATE community_test_activity SET status=?,publish_time=IF(?='草稿',NULL,COALESCE(publish_time,NOW())),
            update_by=? WHERE id=? AND del_flag=0
            """,status,status,me(),id));
    }

    public record ActivityType(String id,String name,int sort,boolean enabled){}
    @Transactional
    public void activityType(ActivityType t){
        require(can("activity:type"));
        String name=text(t.name,50);
        check(t.sort>0&&t.sort<=9999,"请填写 1 至 9999 的顺序");
        if(t.id==null)db.update("INSERT INTO community_activity_type VALUES(?,?,?,?)",Administration.uuid(),name,t.sort,t.enabled);
        else {
            row("SELECT id FROM community_activity_type WHERE id=? FOR UPDATE",t.id);
            if(!t.enabled)ActivityRoute.guard(db,"activity_type",t.id,false);
            changed(db.update("UPDATE community_activity_type SET name=?,sort_no=?,enabled=? WHERE id=?",name,t.sort,t.enabled,t.id));
        }
    }

    public record Registration(String id,String status,boolean created) {}

    @Transactional
    public Registration signup(long id) {
        require(can("signup:add"));
        var activity=row("SELECT a.id,"+ActivityPlan.RECRUITING+" recruiting FROM community_test_activity a"+
            ActivityPlan.join("a")+" WHERE a.id=? AND "+ActivityPlan.status("a")+"='发布' AND a.del_flag=0 FOR UPDATE",id);
        check(((Number)activity.get("recruiting")).intValue()==1,"当前不在招募时间内");
        var previous=db.query("SELECT id,participate_status FROM community_signup WHERE activity_id=? AND user_id=? FOR UPDATE",
            (r,n)->new Registration(r.getString(1),r.getString(2),false),id,me());
        if(!previous.isEmpty())return previous.get(0);
        db.update("UPDATE community_test_activity SET route_locked=1,update_time=update_time WHERE id=?",id);
        db.update("INSERT INTO community_signup(activity_id,user_id,create_by) VALUES(?,?,?)",id,me(),me());
        return new Registration(db.queryForObject("SELECT LAST_INSERT_ID()",String.class),"已报名",true);
    }

    @Transactional
    public void removeSignup(long id,boolean management,Long signupId) {
        require(can(management?"signup:manage":"signup:add"));
        // The member UI also sends the original signup id so an old tab cannot delete a later registration.
        String target=management?"s.id=?":"s.activity_id=? AND s.user_id=?";
        var args=new ArrayList<Object>();
        args.add(id);
        if(!management){
            args.add(me());
            if(signupId!=null){
                target+=" AND s.id=?";
                args.add(signupId);
            }
        }
        changed(db.update("""
            DELETE s FROM community_signup s JOIN community_test_activity a ON a.id=s.activity_id %s
            WHERE %s AND s.participate_status IN ('已报名','参与中') AND a.del_flag=0 AND %s
            """.formatted(ActivityPlan.join("a"),target,ActivityPlan.visible("a")),args.toArray()));
    }

    public String testEntry(long id) {
        require(can("portal:view"));
        var urls=db.queryForList("""
            SELECT pl.login_url FROM community_test_activity a
            JOIN community_activity_plan pl ON pl.activity_id=a.id
            JOIN community_signup s ON s.activity_id=a.id
            WHERE a.id=? AND a.del_flag=0 AND a.status IN ('自动','进行中')
            AND s.user_id=? AND s.participate_status IN ('已报名','参与中')
            AND pl.test_start<=%s AND %s<pl.test_end
            """.formatted(ActivityPlan.NOW,ActivityPlan.NOW),String.class,id,me());
        check(!urls.isEmpty(),"仅已报名或参与中的成员可在测试时间内进入");
        return urls.get(0);
    }

    public record Product(String id,String name,String description,int sort,int status,String picture) {}

    private String lockProducts(){
        require(can("product:manage"));
        return (String)row("SELECT id FROM sys_dict WHERE dict_code='community_product' AND del_flag=0 FOR UPDATE").get("id");
    }

    @Transactional
    public void product(Product p){
        String dict=lockProducts();
        check(p.sort>=1 && p.sort<=MAX_CATALOG_SORT && (p.status==1 || p.status==0),"顺序应为 1 至 999999，状态应为启用或停用");
        String name=text(p.name,50),description=optional(p.description,200);
        String id=p.id==null?UUID.randomUUID().toString().replace("-",""):text(p.id,32);
        check(db.queryForList("SELECT id FROM sys_dict_item WHERE dict_id=? AND item_text=? AND id<>?",dict,name,id).isEmpty(),
            "产品名称已存在");
        reserveSort(db.queryForList("SELECT id,sort_order sort_no FROM sys_dict_item WHERE dict_id=? ORDER BY sort_order,id FOR UPDATE",dict),
            id,p.sort,"UPDATE sys_dict_item SET sort_order=?,update_by=?,update_time=NOW() WHERE id=?");
        // Only the label is editable. Feedback and exports use the stable dictionary code.
        if(p.id!=null&&p.status==0)ActivityRoute.guard(db,"product_code",row("SELECT item_value FROM sys_dict_item WHERE id=? AND dict_id=?",id,dict).get("item_value"),false);
        if(p.id==null)db.update("""
            INSERT INTO sys_dict_item(id,dict_id,item_text,item_value,description,sort_order,status,create_by,create_time)
            VALUES(?,?,?,?,?,?,?,?,NOW())
            """,id,dict,name,id,description,p.sort,p.status,me());
        else changed(db.update("""
            UPDATE sys_dict_item SET item_text=?,description=?,sort_order=?,status=?,update_by=?,update_time=NOW()
            WHERE id=? AND dict_id=?
            """,name,description,p.sort,p.status,me(),id,dict));
        Pictures.save(db,"products",id,p.picture);
    }

    @Transactional
    public void removeProduct(String id){
        String dict=lockProducts();
        var product=row("SELECT id,item_value FROM sys_dict_item WHERE dict_id=? AND id=? FOR UPDATE",dict,id);
        ScopeManagement.unused(db,"product",product.get("item_value"));
        ActivityRoute.guard(db,"product_code",product.get("item_value"),true);
        check(db.queryForList("SELECT id FROM community_issue WHERE product_code=? LIMIT 1",product.get("item_value")).isEmpty(),
            "该产品已关联反馈，请改为停用");
        changed(db.update("DELETE FROM sys_dict_item WHERE dict_id=? AND id=?",dict,id));
        Pictures.save(db,"products",product.get("id"),"");
    }

    private static final String PRODUCTS = """
        SELECT p.item_value AS code,p.item_text AS name,p.status FROM sys_dict_item p JOIN sys_dict d ON d.id=p.dict_id
        WHERE d.dict_code='community_product' AND d.del_flag=0
        """;
    public List<Map<String,Object>> products() {
        return db.queryForList(PRODUCTS+" ORDER BY p.sort_order,p.id");
    }

    private String productName(String code) {
        return (String)row(PRODUCTS+" AND BINARY p.item_value=? AND p.status=1 FOR SHARE",code).get("name");
    }

    @Transactional
    public void classify(long id,long category){
        FeedbackAccess.lock(db,id);
        var before=FeedbackAccess.classification(db,id);
        row("SELECT id FROM community_category WHERE id=? AND status=1 AND del_flag=0 FOR SHARE",category);
        changed(db.update("UPDATE community_issue SET category_id=?,update_by=? WHERE id=? AND del_flag=0",category,me(),id));
        FeedbackAccess.audit(db,id,before);
    }

    @Transactional
    public void mapProduct(long id,String code,String version) {
        FeedbackAccess.lock(db,id);
        var before=FeedbackAccess.classification(db,id);
        code=text(code,100);
        productName(code);
        changed(db.update("""
            UPDATE community_issue SET product_code=?,product_version=?,product_confirmed_by=?,product_confirmed_at=NOW(),update_by=?
            WHERE id=? AND del_flag=0 AND product_code IS NULL AND TRIM(product_ref)<>''
            """,code,optional(version,50),me(),me(),id));
        FeedbackAccess.audit(db,id,before);
    }

    @Transactional
    public long issue(Issue i) {
        require(can("issue:add"));
        Accounts.speaking(db);
        if(i.activity!=null) {
            var activity=row("""
                SELECT a.product_code,a.product_version,a.category_id,a.feedback_type,a.activity_type,%s status, %s accepting, s.participate_status participation
                FROM community_test_activity a %s
                LEFT JOIN community_signup s ON s.activity_id=a.id AND s.user_id=?
                WHERE a.id=? AND a.del_flag=0 FOR SHARE
                """.formatted(ActivityPlan.status("a"),ActivityPlan.FEEDBACK,ActivityPlan.join("a")),me(),i.activity);
            check("进行中".equals(activity.get("status")),"仅进行中的测试活动可提交反馈");
            check(((Number)activity.get("accepting")).intValue()==1,"当前不在问题与建议开放时间内");
            check(List.of("已报名","参与中","已完成").contains(String.valueOf(activity.get("participation"))),"请先报名参与该测试");
            var route=ActivityRoute.from(activity,false);
            if(route.complete()){
                if(optional(i.product,100)!=null)check(productName(route.productCode()).equals(i.product),"关联产品与活动不符");
                i=route.inherit(i);
            }
        }
        if(i.category!=null) row("SELECT id FROM community_category WHERE id=? AND status=1",i.category);
        String code=optional(i.productCode,100),version=optional(i.productVersion,50),name=optional(i.product,100);
        if(code!=null) name=productName(code);
        else if(name!=null) {
            code=switch(name) {
                case "数据看板","数据看板 2.0" -> "DASHBOARD";
                case "移动端" -> "MOBILE";
                case "工作台" -> "WORKSPACE";
                case "写作助手" -> "WRITING";
                default -> null;
            };
            if(code!=null) productName(code);
            if("数据看板 2.0".equals(name) && version==null) version="2.0";
        }
        check(code!=null || version==null,"请先选择产品");
        var rich = new RichContent(i.attachmentIds);
        var body = rich.read(i.content,i.contentHtml,1000);
        db.update("""
            INSERT INTO community_issue(type,title,content,content_html,attachment_ids,product_ref,activity_id,category_id,create_by,
                product_code,product_version,next_actor)
            VALUES(?,?,?,?,?,?,?,?,?,?,?,'公司')
            """,choice(i.type,"产品问题","改进建议","测试反馈"),text(i.title,100),body.plain(),body.html(),
            rich.attachmentCsv(),name,i.activity,i.category,me(),code,version);
        long id=lastId();
        rich.bind(files,"issue",id);
        append(id,null,"待处理","提交",new Feedback(null,"已收到反馈，等待产品团队处理。",null,null,null,null,null,null));
        return id;
    }

    enum Operation { FOLLOWUP, CORRECT, HANDLE }
    static class Conflict extends RuntimeException {}
    private static final List<String> STATES=List.of("待处理","处理中","已解决","已关闭");

    @Transactional
    public void handle(long id,Feedback f,Operation operation) {
        Accounts.speaking(db);
        boolean append="管理补充".equals(f.action)||(!can("feedback:reply")&&f.action==null);
        if(operation!=Operation.FOLLOWUP) FeedbackAccess.verify(db,id,operation==Operation.CORRECT?"feedback:correct":append?"feedback:append":"feedback:reply");
        var issue=row("SELECT status,create_by,next_actor FROM community_issue WHERE id=? AND del_flag=0 FOR UPDATE",id);
        String previous=(String)issue.get("status"),next=previous,actor=(String)issue.get("next_actor"),action;
        switch(operation) {
            case FOLLOWUP -> require(can("feedback:followup") && me().equals(issue.get("create_by")));
            case CORRECT -> require(can("feedback:correct"));
            case HANDLE -> require(staff());
        }
        // Current reads even if Shiro has already created a transaction snapshot.
        var last=db.queryForList("""
            SELECT id,to_status FROM community_feedback_handle
            WHERE issue_id=? AND del_flag=0 ORDER BY id DESC LIMIT 1 FOR UPDATE
            """,id);
        long version=last.isEmpty()?0:((Number)last.get(0).get("id")).longValue();
        if(f.lastHistoryId==null || version!=f.lastHistoryId) throw new Conflict();
        check(last.isEmpty() || previous.equals(last.get(0).get("to_status")),"处理记录与状态不一致，请联系管理员");
        if(operation==Operation.CORRECT) {
            check(f.status!=null && STATES.contains(f.status) && !previous.equals(f.status),"请选择不同状态，原状态请用追加补充");
            next=f.status;
            actor=STATES.indexOf(next)<2?"公司":"无需动作";
            action="状态更正";
        } else {
            check(!"已关闭".equals(previous),"反馈已关闭，请联系管理员重新打开");
            if(operation==Operation.FOLLOWUP) {
                check(f.status==null,"跟进不能指定状态");
                action=choice(f.action,"补充信息","继续追问");
                actor="公司";
            } else if(append) {
                check(f.status==null || previous.equals(f.status),"请使用状态更正");
                action="管理补充";
            } else if("请求补充".equals(f.action)) {
                check(STATES.indexOf(previous)<2,"该状态不能请求补充");
                next="处理中";
                actor="用户";
                action="请求补充";
            } else {
                next=f.status;
                check(next!=null && STATES.indexOf(next)>=STATES.indexOf(previous),"不能回退处理进度");
                actor=STATES.indexOf(next)<2?"公司":"无需动作";
                action="公司回复";
            }
        }
        db.update("UPDATE community_issue SET status=?,next_actor=?,update_by=? WHERE id=?",next,actor,me(),id);
        append(id,previous,next,action,f);
        if(Boolean.TRUE.equals(f.helpful)){
            require("公司回复".equals(action));
            Honors.confirm(db,id,new Honors.Confirmation(true,f.remark,f.honorVersion));
        }
    }

    private void append(long id,String from,String to,String action,Feedback feedback) {
        var rich = new RichContent(feedback.attachmentIds);
        var body = rich.read(feedback.remark,feedback.contentHtml,500);
        db.update("""
            INSERT INTO community_feedback_handle(issue_id,from_status,to_status,action,reply_content,content_html,attachment_ids,handler,create_by)
            VALUES(?,?,?,?,?,?,?,?,?)
            """,id,from,to,action,body.plain(),body.html(),rich.attachmentCsv(),me(),me());
        rich.bind(files,"feedback",lastId());
    }
}
