package org.jeecg.modules.community;

import org.apache.shiro.authz.AuthorizationException;
import org.apache.shiro.authz.annotation.Logical;
import org.apache.shiro.authz.annotation.RequiresPermissions;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Set;
import jakarta.servlet.http.HttpServletRequest;
import static org.jeecg.modules.community.Community.*;

@RestController
@RequestMapping("/community")
@RequiresPermissions("community:portal:view")
public class CommunityController {
    private final Community service;
    private final Assistant assistant;
    public CommunityController(Community service, Assistant assistant) {
        this.service=service;
        this.assistant=assistant;
    }

    @org.springframework.beans.factory.annotation.Autowired Accounts accounts;
    @org.springframework.beans.factory.annotation.Autowired Recovery recovery;

    @org.springframework.beans.factory.annotation.Autowired Administration administration;
    @org.springframework.beans.factory.annotation.Autowired Site site;

    @org.springframework.beans.factory.annotation.Autowired ScopeManagement scopes;
    @GetMapping("/scope/options")
    public Object scopeOptions(@RequestParam String dimension,@RequestParam(defaultValue="") String keyword,
                               @RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="false") boolean all){
        return scopes.options(dimension,keyword,page,all);
    }
    @PostMapping("/scope/preview")
    public Object scopePreview(@RequestBody ScopeManagement.Scope scope){return scopes.preview(scope);}
    @PostMapping("/scope/group")
    public Object scopeGroup(@RequestBody ScopeManagement.Group group){return scopes.group(group);}

    @GetMapping("/access/{area}")
    public Object staff(@PathVariable String area,@RequestParam Map<String,String> options){return administration.list(area,options);}
    @PostMapping("/access/{area}")
    public Object staffEdit(@PathVariable String area,@RequestBody Administration.Edit edit){return administration.save(area,edit);}
    @GetMapping("/site")
    public Object configuration(){return site.state();}
    @GetMapping("/site/preview")
    public Object sitePreview(@RequestParam long source){return site.preview(source);}
    @GetMapping("/site/history")
    public Object siteHistory(@RequestParam long source){return site.history(source);}
    @PostMapping("/site/{action}")
    public void configure(@PathVariable String action,@RequestBody Site.Change change){site.apply(action,change);}
    @PostMapping("/site/image")
    public Object uploadBanner(@RequestBody Map<String,String> input){return Map.of("image",site.upload(input.get("image")));}
    @GetMapping("/site/image/{id}")
    public Object banner(@PathVariable String id){
        var image=site.image(id,false);
        check(image!=null,"横幅不存在");
        return Map.of("url","data:image/jpeg;base64,"+java.util.Base64.getEncoder().encodeToString(image));
    }
    @PostMapping("/follow/{key}")
    public void follow(@PathVariable String key){site.follow(key);}

    @org.springframework.beans.factory.annotation.Autowired Honors honors;
    @PostMapping("/honors/visit")
    @Grant("community:portal:view")
    public void visit(){Honors.recordVisit(service.jdbc(),actor().getId());}
    @GetMapping("/honors")
    public Object honors(@RequestParam Map<String,String> filters){return honors.mine(filters,null);}
    @PostMapping("/honors/display")
    public Object display(@RequestBody Honors.Display input){return honors.mine(Map.of(),input);}
    @PostMapping("/honors/feedback/{id}")
    public void contribution(@PathVariable long id,@RequestBody Honors.Confirmation input){honors.confirm(id,input);}
    @GetMapping("/honors/manage")
    public Object honorRules(@RequestParam(defaultValue="1") int page){return honors.operations(page);}
    @PostMapping("/honors/review")
    public void honorReview(@RequestBody Honors.Decision input){honors.review(input);}
    @PostMapping("/honors/rebuild")
    public Object rebuild(@RequestBody Honors.Rebuild input){return honors.rebuild(input);}

    @PostMapping("/profile/{action}")
    public void settings(@PathVariable String action,@RequestBody Accounts.Settings settings){accounts.update(action,settings);}
    @PostMapping("/email/request")
    public void email(@RequestBody Recovery.Mail input){recovery.send(input,true);}
    @PostMapping("/email/bind")
    public void bind(@RequestBody Recovery.Mail input){recovery.finish(input,true);}
    @GetMapping("/users")
    @Grant("community:users:view")
    public Object members(@RequestParam(defaultValue="") String keyword,@RequestParam(defaultValue="") String state,
          @RequestParam(defaultValue="") String sort,@RequestParam(defaultValue="1") int page,
          @RequestParam(defaultValue="20") int size,@RequestParam(defaultValue="") String id){
        return accounts.members(keyword,state,sort,page,size,id);
    }
    @PostMapping("/users/{id}")
    @Grant("community:users:manage")
    public void restrict(@PathVariable String id,@RequestBody Accounts.Decision decision){accounts.moderate(id,decision);}

    @org.springframework.beans.factory.annotation.Autowired Lists lists;

    @org.springframework.beans.factory.annotation.Autowired IssueExport issueExport;
    @GetMapping("/issues/export")
    @Grant("community:issue:export")
    public void export(@RequestParam Map<String,String> options,jakarta.servlet.http.HttpServletResponse response)throws java.io.IOException{
        issueExport.write(options,response);
    }

    @org.springframework.beans.factory.annotation.Autowired MyRecords mine;
    @GetMapping("/mine/{kind}")
    public Object mine(@PathVariable String kind,@RequestParam Map<String,String> options){return mine.page(kind,options);}

    @GetMapping("/list/{kind}")
    public Object page(@PathVariable String kind,@RequestParam Map<String,String> options){
        return lists.page(kind,options,"true".equals(options.get("admin"))?Lists.Scope.MANAGEMENT:Lists.Scope.FRONT);
    }
    public record Vote(Boolean liked){}
    @PostMapping("/like/{kind}/{id}")
    public Object like(@PathVariable String kind,@PathVariable long id,@RequestBody Vote vote){
        check(vote.liked()!=null,"请指定点赞状态");
        return lists.like(kind,id,vote.liked());
    }

    @org.springframework.beans.factory.annotation.Autowired Dashboard dashboard;
    @GetMapping("/dashboard")
    public Object dashboard(){return dashboard.home();}
    @PostMapping("/dashboard/preview")
    public Object preview(@RequestBody Dashboard.Layout layout){return dashboard.preview(layout);}
    @PostMapping("/dashboard/save")
    public void layout(@RequestBody Dashboard.Layout layout,@RequestParam(defaultValue="false") boolean undo){dashboard.save(layout,undo);}

    @GetMapping("/home")
    @Grant("community:portal:view")
    public Map<String,Object> home(@RequestParam(defaultValue="false") boolean legacy,@RequestParam(defaultValue="false") boolean admin) {
        var data=service.snapshot(legacy && System.getenv("COMMUNITY_TEST_MAIL")!=null);
        var profile=accounts.profile();
        data.put("profile",profile);
        data.put("overrides",service.overrides());
        data.put("name",profile.get("realname"));
        data.put("mailReady",recovery.ready());
        if(admin&&can("home:view")){
            var db=service.jdbc();
            var stats=new java.util.LinkedHashMap<String,Object>();
            if(can("activities:view"))stats.put("activities",db.queryForObject("SELECT COUNT(*) FROM community_test_activity WHERE del_flag=0",Long.class));
            if(can("signups:view"))stats.put("signups",db.queryForObject("SELECT COUNT(*) FROM community_signup",Long.class));
            if(can("issues:view"))stats.putAll(db.queryForMap("SELECT COUNT(IF(status='待处理',1,NULL)) waiting,COUNT(IF(status='已解决',1,NULL)) solved FROM community_issue x WHERE del_flag=0 AND "+FeedbackAccess.predicate("x","issues:view"),actor().getId()));
            data.put("stats",stats);
        }
        data.put("agentProvider",assistant.agentProvider());
        data.put("avatarEnabled",avatar.configured() && can("ai:chat"));
        return data;
    }

    @PostMapping("/category")
    @Grant("community:category:manage")
    public void category(@RequestBody Category request) { service.category(request); }

    @DeleteMapping("/category/{id}")
    @Grant("community:category:manage")
    public void removeCategory(@PathVariable long id) {
        service.removeCategory(id);
    }

    @PostMapping("/product")
    @Grant("community:product:manage")
    public void product(@RequestBody Product request) { service.product(request); }

    @DeleteMapping("/product/{id}")
    @Grant("community:product:manage")
    public void removeProduct(@PathVariable String id) { service.removeProduct(id); }

    @PostMapping("/circle")
    @Grant("community:circle:manage")
    public void circle(@RequestBody Circle request) { service.circle(request); }

    @PostMapping("/membership/{id}/{join}")
    @Grant("community:circle:join")
    public void membership(@PathVariable long id,@PathVariable boolean join) { service.membership(id,join,me()); }

    @GetMapping("/member/candidates")
    @Grant("community:circle:manage")
    public Object candidates(@RequestParam(defaultValue="0") long circle,@RequestParam(defaultValue="") String keyword,@RequestParam(defaultValue="1") int page) {
        return service.candidates(keyword,page,circle);
    }

    @PostMapping("/member/{circle}/{username}")
    @Grant("community:circle:manage")
    public void add(@PathVariable long circle,@PathVariable String username) { service.membership(circle,true,username); }

    @DeleteMapping("/member/{circle}/{username}")
    @Grant("community:circle:manage")
    public void remove(@PathVariable long circle,@PathVariable String username) { service.membership(circle,false,username); }

    @PostMapping("/post")
    @Grant(value={"community:post:add","community:post:edit","community:post:moderate"},logical=Logical.OR)
    public void post(@RequestBody Post request) {
        if(request.id()!=null) require(can("post:edit") || can("post:moderate"));
        service.post(request);
    }

    @PostMapping("/reply")
    @Grant(value={"community:reply:add","community:post:moderate"},logical=Logical.OR)
    public Object reply(@RequestBody Reply request) { return service.reply(request); }

    @DeleteMapping("/post/{id}")
    @Grant("community:post:moderate")
    public void removePost(@PathVariable long id) {
        service.removePost(id);
    }

    @DeleteMapping("/reply/{id}")
    @Grant("community:post:moderate")
    public void removeReply(@PathVariable long id) {
        service.removeReply(id);
    }

    @GetMapping("/activity/types")
    @Grant("community:activities:view")
    public Object types(){return service.jdbc().queryForList("SELECT * FROM community_activity_type ORDER BY sort_no,id");}
    @PostMapping("/activity/types")
    @Grant("community:activity:type")
    public void editType(@RequestBody Community.ActivityType type){service.activityType(type);}
    @PostMapping("/activity/preview")
    @Grant("community:activity:publish")
    public Object previewRoute(@RequestBody ActivityRoute route){return route.preview(service.jdbc());}

    @PostMapping("/activity")
    @Grant("community:activity:publish")
    public void activity(@RequestBody Activity request) { service.activity(request); }

    @PostMapping("/activity/{id}/status")
    @Grant("community:activity:publish")
    public void activityStatus(@PathVariable long id,@RequestBody Map<String,String> body) {
        service.changeActivityStatus(id,body.get("status"),Boolean.parseBoolean(body.get("acceptFallback")));
    }

    @DeleteMapping("/activity/{id}")
    @Grant("community:activity:delete")
    public void removeActivity(@PathVariable long id) {
        service.removeActivity(id);
    }

    @PostMapping("/activity/{id}/entry")
    @Grant("community:portal:view")
    public Map<String,String> testEntry(@PathVariable long id) { return Map.of("url",service.testEntry(id)); }

    @PostMapping("/signup/{id}")
    @Grant("community:signup:add")
    public void signup(@PathVariable long id) { service.signup(id); }

    @PostMapping("/signup/{id}/exit")
    @Grant("community:signup:add")
    public void exit(@PathVariable long id,@RequestParam(required=false) Long signupId) {
        service.removeSignup(id,false,signupId);
    }

    @PostMapping({"/participation/{id}/kick","/participation/{id}/exit"})
    @Grant("community:signup:manage")
    public void removeParticipant(@PathVariable long id) { service.removeSignup(id,true,null); }

    public record Progress(String status,String remark) {}
    @PostMapping("/participation/{id}")
    @Grant("community:signup:manage")
    public void participation(@PathVariable long id,@RequestBody Progress p) {
        service.changed(service.jdbc().update("UPDATE community_signup SET participate_status=?,remark=?,update_by=? WHERE id=?",
            choice(p.status,"已报名","参与中","已完成"),optional(p.remark,200),me(),id));
    }

    @PostMapping("/issue")
    @Grant("community:issue:add")
    public Map<String,Long> issue(@RequestBody Issue request) { return Map.of("id",service.issue(request)); }

    @GetMapping("/products")
    @Grant("community:portal:view")
    public Object products() { return service.products(); }

    public record Mapping(String productCode,String productVersion) {}
    @PostMapping("/issue/{id}/product")
    @Grant("community:issue:manage")
    public void mapProduct(@PathVariable long id,@RequestBody Mapping m) {
        service.mapProduct(id,m.productCode(),m.productVersion());
    }

    @PostMapping("/feedback/{id}/followup")
    @Grant("community:feedback:followup")
    public void followup(@PathVariable long id,@RequestBody Feedback feedback) {
        service.handle(id,feedback,Operation.FOLLOWUP);
    }

    @PostMapping("/feedback/{id}/correct")
    @Grant("community:feedback:correct")
    public void correct(@PathVariable long id,@RequestBody Feedback feedback) {
        service.handle(id,feedback,Operation.CORRECT);
    }

    @ExceptionHandler(Conflict.class)
    public ResponseEntity<?> conflict() {
        return ResponseEntity.status(409).body(Map.of("message","处理记录已更新，请核对最新时间线后重新提交"));
    }

    @PostMapping("/classify/{id}/{category}")
    @Grant("community:issue:manage")
    public void classify(@PathVariable long id,@PathVariable long category) {
        service.classify(id,category);
    }

    @PostMapping("/feedback/{id}")
    @Grant(value={"community:feedback:reply","community:feedback:append"},logical=Logical.OR)
    public void feedback(@PathVariable long id,@RequestBody Feedback feedback) { service.handle(id,feedback,Operation.HANDLE); }

    private static String field(Map<String,Object> input,String key) {
        check(input.get(key) instanceof String,"请求字段无效");
        return (String)input.get(key);
    }

    private Assistant.Context context(HttpServletRequest http,String session) {
        return Assistant.context(session,http.getHeader("X-Access-Token"));
    }

    @PostMapping("/ai/session")
    @Grant({"community:portal:view","community:ai:chat"})
    public Object session(HttpServletRequest http) {
        return assistant.session(context(http,"new"),false);
    }

    @PostMapping("/ai/clear")
    @Grant({"community:portal:view","community:ai:chat"})
    public Object clear(HttpServletRequest http) {
        return assistant.session(context(http,http.getHeader("X-Community-Session")),true);
    }

    @PostMapping("/ai/preference")
    @Grant({"community:portal:view","community:ai:chat"})
    public Object preference(@RequestBody Map<String,Object> input,HttpServletRequest http) {
        check(input.keySet().equals(Set.of("preference")),"偏好字段无效");
        return assistant.preference(context(http,http.getHeader("X-Community-Session")),field(input,"preference"));
    }

    @ExceptionHandler(ConversationMemory.Replaced.class)
    public ResponseEntity<?> replaced() {
        return ResponseEntity.status(403).body(Map.of("code","SESSION_REPLACED","message","对话已更换，请重新提问。"));
    }

    @ExceptionHandler(ConversationMemory.Expired.class)
    public ResponseEntity<?> expired() {
        return ResponseEntity.status(410).body(Map.of("message","对话已过期，请重新提问。"));
    }

    @PostMapping("/ai/agent")
    @Grant({"community:portal:view","community:ai:chat"})
    public ResponseEntity<?> agent(@RequestBody Map<String,Object> input,HttpServletRequest http) {
        check(input.keySet().equals(Set.of("sessionId","utterance")),"对话字段无效");
        String session=field(input,"sessionId");
        require(session.equals(http.getHeader("X-Community-Session")));
        return response(assistant.askAgent(context(http,session),field(input,"utterance")));
    }

    @org.springframework.beans.factory.annotation.Autowired AvatarPlayback avatar;

    @PostMapping("/ai/avatar")
    @Grant({"community:portal:view","community:ai:chat"})
    public void speak(@RequestBody Map<String,Object> input,HttpServletRequest http,
                      jakarta.servlet.http.HttpServletResponse response) throws java.io.IOException {
        check(input.keySet().equals(Set.of("playbackId")),"播报字段无效");
        avatar.stream(context(http,http.getHeader("X-Community-Session")),field(input,"playbackId"),response);
    }

    @PostMapping("/ai/prepare-signup")
    @Grant({"community:portal:view","community:ai:chat","community:signup:add"})
    public ResponseEntity<?> select(@RequestBody Map<String,Object> input,HttpServletRequest http) {
        check(input.size()==1,"只能选择活动编号");
        return response(assistant.select(context(http,http.getHeader("X-Community-Session")),field(input,"activityId")));
    }

    @PostMapping("/ai/confirm")
    @Grant({"community:portal:view","community:ai:chat"})
    public ResponseEntity<?> confirm(@RequestBody Map<String,Object> input,HttpServletRequest http) {
        return decision(http,input,false);
    }

    @PostMapping("/ai/cancel")
    @Grant({"community:portal:view","community:ai:chat"})
    public ResponseEntity<?> cancel(@RequestBody Map<String,Object> input,HttpServletRequest http) {
        return decision(http,input,true);
    }

    private ResponseEntity<?> decision(HttpServletRequest http,Map<String,Object> input,boolean cancel) {
        check(input.size()==1||(!cancel&&input.size()==2&&input.containsKey("route")),"只能提交待办编号和活动归属");
        ActivityRoute route=input.get("route")==null?null:new com.fasterxml.jackson.databind.ObjectMapper().convertValue(input.get("route"),ActivityRoute.class);
        return response(assistant.finish(context(http,http.getHeader("X-Community-Session")),field(input,"actionId"),cancel,route));
    }

    private ResponseEntity<?> response(Assistant.Answer result) {
        return ResponseEntity.status(switch(result.result()) {
            case "denied" -> 403;
            case "failed" -> 422;
            default -> 200;
        }).body(result);
    }

    @ExceptionHandler({Denied.class, AuthorizationException.class})
    public ResponseEntity<?> denied() { return ResponseEntity.status(403).body(Map.of("message","没有该操作权限")); }

    @ExceptionHandler({IllegalArgumentException.class,DataIntegrityViolationException.class})
    public ResponseEntity<?> invalid(Exception e) {
        String message=e instanceof IllegalArgumentException ? e.getMessage() :
            e instanceof DuplicateKeyException ? "名称已存在" : "记录已关联其他内容，请改为停用";
        return ResponseEntity.badRequest().body(Map.of("message",message));
    }
}
