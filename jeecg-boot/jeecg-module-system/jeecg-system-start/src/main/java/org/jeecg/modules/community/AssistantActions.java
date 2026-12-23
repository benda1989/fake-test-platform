package org.jeecg.modules.community;

import com.alibaba.fastjson.JSON;
import org.jeecg.common.api.CommonAPI;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import static org.jeecg.modules.community.Community.*;
import org.jeecg.modules.community.AgentTools.Call;

/** Java owns the draft, target snapshot and receipt. No tool accepts a confirmation flag. */
@Service
class AssistantActions {
    record Draft(Map<String,String> fields,String target) {}
    record Receipt(String reply,String objectId,String status) {}
    private final Community service;
    private final Lists lists;
    private final ActivityCatalog catalog;
    private final JdbcTemplate db;
    private final CommonAPI permissions;

    AssistantActions(Community service,ActivityCatalog catalog,JdbcTemplate db,CommonAPI permissions,Lists lists) {
        this.lists=lists;
        this.service=service;
        this.catalog=catalog;
        this.db=db;
        this.permissions=permissions;
    }

    static String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch(NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    void authorize(String tool) {
        String permission=switch(tool) {
            case "prepare_signup" -> "signup:add";
            case "list_joinable_circles" -> "circle:join";
            case "suggest" -> "issue:add";
            case "publish" -> "activity:publish";
            case "first" -> "category:manage";
            default -> "ai:chat";
        };
        // Also consult current Jeecg grants: a cached Shiro grant alone cannot authorize a pending write.
        Set<String> live=permissions.queryUserAuths(actor().getId());
        for(String action:List.of("portal:view","ai:chat",permission))
            require(can(action) && live.contains("community:"+action));
    }

    private List<Map<String,Object>> order(boolean lock) {
        return db.queryForList("SELECT id,name,sort_no,status FROM community_category WHERE del_flag=0 ORDER BY sort_no,id"+(lock?" FOR UPDATE":""));
    }

    // Keep rich content out of agent prompts. Changes to links, images or files also invalidate the preview.
    private String activityDigest(ActivityCatalog.Detail activity) {
        var media=service.row("""
            SELECT content_html,requirement_html,arrangement_html,attachment_ids %s
            FROM community_test_activity a %s WHERE a.id=? AND %s
            """.formatted(ActivityPlan.TIMES,ActivityPlan.join("a"),ActivityPlan.RECRUITING),ActivityCatalog.id(activity.id()));
        return digest(activity.toString()+JSON.toJSONString(media));
    }

    private Draft vote(String action,String kind,String id) {
        String label=switch(kind) {
            case "posts" -> "帖子";
            case "replies" -> "回复";
            case "activities" -> "活动";
            case "circles" -> "圈子";
            default -> throw new Denied();
        };
        String title=lists.voteTarget(kind,ActivityCatalog.id(id));
        String change=(action.equals("like")?"点赞":"取消点赞")+" · "+label+" #"+id;
        return new Draft(Map.of("kind",kind,"targetId",id,"title",title.substring(0,Math.min(120,title.length())),
            "change",change),digest(change+"|"+title));
    }

    Draft draft(Call call) {
        authorize(call.name());
        var p=call.params();
        Map<String,String> fields=new TreeMap<>();
        String target="";
        switch(call.name()) {
            case "like","unlike" -> { return vote(call.name(),(String)p.get("kind"),(String)p.get("targetId")); }
            case "prepare_signup" -> {
                String id=(String)p.get("activityId");
                var activity=catalog.detail(ActivityCatalog.id(id),false)
                    .orElseThrow(()->new IllegalArgumentException("活动不可用"));
                check("发布".equals(activity.status()),"活动不在招募中，不能报名");
                fields.put("activityId",id);
                fields.put("title",activity.title());
                fields.put("content",activity.content());
                fields.put("requirement",activity.requirement());
                fields.put("arrangement",activity.arrangement());
                fields.put("status",activity.status());
                fields.put("signupStatus",catalog.mySignups(List.of(id)).getOrDefault(id,"未报名"));
                target=activityDigest(activity);
            }
            case "first" -> {
                String name=text((String)p.get("category"),50);
                var rows=order(false);
                var category=rows.stream().filter(r->name.equals(r.get("name"))).findFirst()
                    .orElseThrow(()->new IllegalArgumentException("未找到这个板块"));
                check(rows.size()<=MAX_CATALOG_SORT,"板块数量超过排序上限");
                fields.put("categoryId",category.get("id").toString());
                fields.put("title",name);
                fields.put("change","移到全部板块的第一位，其他板块依次后移");
                target=digest(JSON.toJSONString(rows));
            }
            case "publish" -> {
                String title=text((String)p.get("title"),100);
                fields.put("title",title);
                fields.put("content",title+"，请记录使用过程和遇到的问题。");
                fields.put("requirement","社区成员均可报名");
                fields.put("arrangement","报名后参与体验，通过问题建议提交测试反馈。");
                fields.put("status","发布");
            }
            case "suggest" -> {
                String body=text((String)p.get("content"),1000);
                fields.put("title",body.substring(0,Math.min(60,body.length())));
                fields.put("type","改进建议");
                fields.put("content",body);
            }
            default -> throw new Denied();
        }
        return new Draft(fields,target);
    }

    Receipt apply(String tool,Map<String,String> p,String target,ActivityRoute route) {
        authorize(tool);
        return switch(tool) {
            case "like","unlike" -> {
                String kind=p.get("kind"),id=p.get("targetId");
                check(vote(tool,kind,id).target().equals(target),"内容已变化，请重新预览。");
                boolean wanted=tool.equals("like");
                lists.like(kind,ActivityCatalog.id(id),wanted);
                String status=wanted?"已点赞":"已取消点赞";
                yield new Receipt(status+"。",id,status);
            }
            case "prepare_signup" -> {
                long id=ActivityCatalog.id(p.get("activityId"));
                var current=catalog.detail(id,true);
                check(current.isPresent() && activityDigest(current.get()).equals(target),"活动信息或状态已变化，请重新查询");
                var r=service.signup(id);
                yield new Receipt(r.created()?"报名成功":"已有报名记录，未重复报名",r.id(),r.status());
            }
            case "suggest" -> {
                long id=service.issue(new Issue(p.get("type"),p.get("title"),p.get("content"),null,null,null));
                yield new Receipt("已提交改进建议，可在反馈进度中跟进。",String.valueOf(id),"待处理");
            }
            case "publish" -> {
                long id=service.activity(new Activity(null,p.get("title"),p.get("content"),p.get("requirement"),p.get("arrangement"),p.get("status"),route));
                yield new Receipt("已发布测试活动。",String.valueOf(id),"发布");
            }
            case "first" -> {
                var rows=order(true);
                check(target.equals(digest(JSON.toJSONString(rows))),"板块信息已变化，请重新预览");
                int position=2;
                for(var r:rows) db.update("UPDATE community_category SET sort_no=?,update_by=? WHERE id=?",
                    r.get("id").toString().equals(p.get("categoryId"))?1:position++,me(),r.get("id"));
                yield new Receipt("「"+p.get("title")+"」已排到第一位。",p.get("categoryId"),"已置顶");
            }
            default -> throw new Denied();
        };
    }
}
