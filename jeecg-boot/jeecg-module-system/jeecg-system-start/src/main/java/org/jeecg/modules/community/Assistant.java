package org.jeecg.modules.community;

import com.alibaba.fastjson.JSON;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.*;
import java.util.function.Supplier;
import static org.jeecg.modules.community.Community.*;
import static org.jeecg.modules.community.AssistantActions.digest;
import org.jeecg.modules.community.AgentTools.Call;

@Service
public class Assistant {
    record Context(String session,String login,long start) {}
    public record Answer(String reply,List<Call> toolCalls,String auditId,String result,Map<String,Object> data) {}

    private final TransactionTemplate transaction;
    @org.springframework.beans.factory.annotation.Autowired Dashboard dashboard;
    @org.springframework.beans.factory.annotation.Autowired Accounts accounts;
    private final CommunityAgent agent;
    private final ConversationMemory memory;
    private final AssistantActions actions;
    private final ActivityCatalog catalog;
    private final JdbcTemplate db;

    @Value("${community.assistant.enabled:true}") private boolean enabled;
    @Value("${community.assistant.writes:true}") private boolean writes;

    Assistant(TransactionTemplate transaction,CommunityAgent agent,ConversationMemory memory,
              AssistantActions actions,ActivityCatalog catalog,JdbcTemplate db) {

        this.transaction=transaction;
        this.agent=agent;
        this.memory=memory;
        this.actions=actions;
        this.catalog=catalog;
        this.db=db;
    }

    static Context context(String session,String credential) {
        require(credential!=null && !credential.isBlank());
        check(session!=null && session.matches("[a-zA-Z0-9_-]{1,64}"),"助手会话无效");
        return new Context(session,digest(credential),System.currentTimeMillis());
    }

    String agentProvider() { return enabled && can("ai:chat")?agent.provider():""; }

    Map<String,Object> session(Context ctx,boolean clear) {
        actions.authorize("ai:chat");
        return memory.start(ctx,clear);
    }

    Map<String,Object> preference(Context ctx,String value) {
        actions.authorize("ai:chat");
        check(enabled && writes,"助手写入暂不可用");
        return Map.of("preference",memory.savePreference(ctx,value));
    }

    Answer askAgent(Context ctx,String utterance) {
        try {
            actions.authorize("ai:chat");
            check(enabled,"助手暂不可用");
            String input=text(utterance,1000);
            require(!AgentTools.forbidden(input));
            var snapshot=memory.read(ctx);
            if(input.matches("(?s).*(密码|验证码|重置链接).*"))
                return log(ctx,"help",null,"answer","请从头像进入个人中心或个人设置，忘记密码可通过登录框找回。请勿在对话里发送凭据。");
            var result=agent.execute(input,snapshot,writes,step->transaction.execute(tx->
                answer(ctx,step.name(),step.source(),null,null,"read","",Map.of())));
            return run(ctx,"agent",null,()->{
                actions.authorize("ai:chat");
                var steps=new ArrayList<>(result.steps());
                Answer response;
                if(!result.changes().isEmpty()){
                    check(writes,"助手写入暂不可用");
                    var draft=dashboard.prepare(result.changes(),ctx);
                    response=prepare(ctx,new Call("dashboard",Map.of(),"agent"),draft);
                    steps.addAll(response.toolCalls());
                } else if(result.draft()!=null) {
                    response="view".equals(result.draft().name()) ? updateView(ctx,result.draft()) : prepare(ctx,result.draft());
                    steps.addAll(response.toolCalls());
                } else {
                    response=answer(ctx,"agent",agent.provider(),null,null,"answer",result.reply(),
                        Map.of("items",result.items(),"records",result.records(),"scope",result.scope()));
                }
                var data=new LinkedHashMap<>(response.data());
                data.put("provider",agent.provider());
                if(!result.guides().isEmpty()) data.put("guides",result.guides());
                if(!result.suggestion().isBlank()) data.put("suggestion",result.suggestion());
                data.putAll(memory.remember(ctx,snapshot,input,response,result));
                return new Answer(response.reply(),steps,response.auditId(),response.result(),data);
            });
        } catch(ConversationMemory.Expired | ConversationMemory.Replaced e) { throw e; }
        catch(Denied e) { return denied(ctx,"agent",null); }
        catch(IllegalArgumentException e) { return log(ctx,"agent",null,"failed",e.getMessage()); }
        catch(Exception e) {
            if(e instanceof InterruptedException) Thread.currentThread().interrupt();
            org.slf4j.LoggerFactory.getLogger(Assistant.class).warn("Agent unavailable: {}",e.getClass().getSimpleName());
            return log(ctx,"agent",null,"failed","智能查询未完成，没有提交变更。请稍后重试。");
        }
    }

    private Answer updateView(Context ctx,Call call) {
        check(writes,"助手写入暂不可用");
        call.params().forEach((key,value)->db.update("""
                INSERT INTO community_page_config(scope,scope_id,config_key,config_value,create_by)
                VALUES('用户',?,?,?,?) ON DUPLICATE KEY UPDATE config_value=?,update_by=?,status=1
                """,actor().getId(),key,JSON.toJSONString(value),me(),JSON.toJSONString(value),me()));
        return answer(ctx,call.name(),call.source(),null,null,"success","已更新你的社区首页，其他账号的设置保持不变。",Map.of());
    }

    Answer select(Context ctx,String activityId) {
        return run(ctx,"prepare_signup",null,()->{
            memory.read(ctx);
            var result=prepare(ctx,new Call("prepare_signup",Map.of("activityId",activityId)));
            memory.read(ctx);
            return result;
        });
    }

    private Answer prepare(Context ctx,Call call) {
        check(enabled && writes,"助手写入暂不可用，请通过社区页面操作");
        return prepare(ctx,call,actions.draft(call));
    }

    private Answer prepare(Context ctx,Call call,AssistantActions.Draft draft){
        require(accounts.allowed(actor().getId(),ctx.login));
        String target=draft.fields().getOrDefault("activityId",draft.fields().get("categoryId"));
        if("prepare_signup".equals(call.name())) {
            String status=catalog.mySignups(List.of(target)).get(target);
            if(status!=null) return answer(ctx,call.name(),call.source(),null,target,"existing",
                "已有报名记录，当前状态为"+status+"。",
                Map.of("status",status));
        }
        // Discard abandoned drafts for this account without touching completed receipts.
        db.update("UPDATE community_ai_action SET state='expired',params_json=NULL WHERE user_id=? AND state='pending' AND expires_at<=NOW(3)",actor().getId());
        String actionId=UUID.randomUUID().toString();
        db.update("""
            INSERT INTO community_ai_action(request_id,user_id,session_id,login_hash,source,tool_name,params_json,target_hash,expires_at)
            VALUES(?,?,?,?,'web',?,?,?,NOW(3)+INTERVAL 5 MINUTE)
            """,actionId,actor().getId(),ctx.session,ctx.login,call.name(),JSON.toJSONString(draft.fields()),draft.target());
        return answer(ctx,call.name(),call.source(),actionId,target,"pending","请核对以下内容，确认后才会提交。",
            Map.of("actionId",actionId,"fields",draft.fields(),"expiresIn",300));
    }

    Answer finish(Context ctx,String actionId,boolean cancel,ActivityRoute route) {
        check(actionId.matches("[a-f0-9-]{36}"),"待办不可用");
        return run(ctx,"decision",actionId,()->{
            actions.authorize("ai:chat");
            memory.read(ctx);
            var rows=db.queryForList("""
                SELECT tool_name,state,params_json,target_hash,receipt,expires_at<=NOW(3) AS expired
                FROM community_ai_action WHERE request_id=? AND user_id=? AND login_hash=? AND session_id=? AND source='web'
                FOR UPDATE
                """,actionId,actor().getId(),ctx.login,ctx.session);
            require(rows.size()==1);
            memory.read(ctx);
            var row=rows.get(0);
            String tool=row.get("tool_name").toString();
            String state=row.get("state").toString();
            if("done".equals(state)) {
                var receipt=JSON.parseObject(row.get("receipt").toString());
                return new Answer(receipt.getString("reply"),List.of(new Call(tool,Map.of(),"web")),
                    receipt.getString("auditId"),"success",receipt.getJSONObject("data"));
            }
            check("pending".equals(state),"expired".equals(state)?"确认已过期，请重新发起":"此待办已失效，请重新发起");
            if(cancel || ((Number)row.get("expired")).intValue()!=0 || !enabled || !writes) {
                String result=cancel?"cancelled":(!enabled||!writes?"disabled":"expired");
                db.update("UPDATE community_ai_action SET state=?,params_json=NULL WHERE request_id=?",result,actionId);
                return answer(ctx,tool,"web",actionId,null,result,cancel?"已取消，没有提交。":
                    "expired".equals(result)?"确认已过期，请重新发起。":"助手已暂停，未提交。",Map.of());
            }
            var params=JSON.parseObject(row.get("params_json").toString(),new com.alibaba.fastjson.TypeReference<Map<String,String>>(){});
            require(accounts.allowed(actor().getId(),ctx.login));
            check(route==null||"publish".equals(tool),"仅发布活动可填写归属");
            var receipt="dashboard".equals(tool)?dashboard.commit(params,row.get("target_hash").toString()):actions.apply(tool,params,row.get("target_hash").toString(),route);
            var data=Map.<String,Object>of("actionId",actionId,"objectId",receipt.objectId(),"status",receipt.status());
            var response=answer(ctx,tool,"web",actionId,receipt.objectId(),"success",receipt.reply(),data);
            db.update("UPDATE community_ai_action SET state='done',params_json=NULL,receipt=? WHERE request_id=?",
                JSON.toJSONString(Map.of("reply",response.reply(),"auditId",response.auditId(),"data",data)),actionId);
            return response;
        });
    }

    // Failures leave the business transaction first. A separate transaction records the reason.
    private Answer run(Context ctx,String tool,String request,Supplier<Answer> task) {
        try { return transaction.execute(tx->task.get()); }
        catch(ConversationMemory.Expired | ConversationMemory.Replaced e) { throw e; }
        catch(Denied e) { return denied(ctx,tool,request); }
        catch(IllegalArgumentException e) { return log(ctx,tool,request,"failed",e.getMessage()); }
        catch(RuntimeException e) { return log(ctx,tool,request,"failed","服务暂不可用，未完成操作。"); }
    }

    private Answer denied(Context ctx,String tool,String request) {
        return log(ctx,tool,request,"denied","权限或参数超出允许范围，未执行操作。");
    }

    private Answer log(Context ctx,String tool,String request,String result,String message) {
        return transaction.execute(tx->{
            String name=tool;
            if(request!=null) {
                var names=db.queryForList("""
                    SELECT tool_name FROM community_ai_action WHERE request_id=? AND user_id=? AND login_hash=? AND session_id=?
                    FOR UPDATE
                    """,String.class,request,actor().getId(),ctx.login,ctx.session);
                if(!names.isEmpty()) {
                    name=names.get(0);
                    db.update("UPDATE community_ai_action SET state='invalid',params_json=NULL WHERE request_id=? AND state='pending'",request);
                }
            }
            return answer(ctx,name,"web",request,null,result,message,Map.of());
        });
    }

    private Answer answer(Context ctx,String tool,String source,String request,String object,String result,
                          String reply,Map<String,Object> data) {
        // No raw chat text, credentials, model arguments or feedback content in the audit log.
        db.update("""
            INSERT INTO community_ai_audit(session_id,user_id,source,request_id,object_id,tool_name,result,model_endpoint,latency_ms,create_by)
            VALUES(?,?,'web',?,?,?,?,?,?,?)
            """,digest(ctx.session),actor().getId(),request,object,tool,result,source,System.currentTimeMillis()-ctx.start,me());
        String id=db.queryForObject("SELECT LAST_INSERT_ID()",String.class);
        return new Answer(reply,tool==null?List.of():List.of(new Call(tool,Map.of(),source)),id,result,data);
    }
}
