package org.jeecg.modules.community;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.*;
import static org.jeecg.modules.community.Community.*;
import static org.jeecg.modules.community.AssistantActions.digest;

@Service
class ConversationMemory {
    static final int MAX_TURNS=30;
    record Target(String kind,String id,String title) {}
    record Turn(String question,String answer,List<Target> targets,String playbackId,long playableUntil) {}
    record State(String sessionId,List<Turn> turns) {}
    record Snapshot(String key,String original,List<Turn> turns,String preference) {}
    static class Expired extends RuntimeException {}
    static class Replaced extends RuntimeException {}
    private static final ObjectMapper JSON=new ObjectMapper();
    // An old request must never recreate an expired or cleared conversation.
    private static final DefaultRedisScript<Long> REPLACE=new DefaultRedisScript<>("""
        if redis.call('GET',KEYS[1]) ~= ARGV[1] then return 0 end
        redis.call('SET',KEYS[1],ARGV[2],'EX',ARGV[3])
        return 1
        """,Long.class);
    private static final DefaultRedisScript<String> RESET=new DefaultRedisScript<>("""
        local previous=redis.call('GET',KEYS[1])
        if ARGV[3] ~= '' then
            if not previous then return nil end
            if cjson.decode(previous).sessionId ~= ARGV[3] then return '' end
        end
        redis.call('SET',KEYS[1],ARGV[1],'EX',ARGV[2])
        return previous
        """,String.class);
    private final StringRedisTemplate redis;
    private final JdbcTemplate db;
    private final int ttl;

    ConversationMemory(StringRedisTemplate redis,JdbcTemplate db,
                       @Value("${community.assistant.context-ttl-seconds:1800}") int ttl) {
        this.redis=redis;
        this.db=db;
        this.ttl=ttl;
    }

    private String key(Assistant.Context ctx) {
        return "community:conversation:v1:"+digest(actor().getId()+":"+ctx.login());
    }

    private static State decode(String raw) {
        if(raw==null) throw new Expired();
        try { return JSON.readValue(raw,State.class); }
        catch(JsonProcessingException e) { throw new Expired(); }
    }

    private static String encode(State state) {
        try { return JSON.writeValueAsString(state); }
        catch(JsonProcessingException e) { throw new IllegalStateException("无法保存上下文"); }
    }

    Map<String,Object> start(Assistant.Context ctx,boolean clear) {
        String id=UUID.randomUUID().toString();
        String next=encode(new State(id,List.of()));
        String previous=redis.execute(RESET,List.of(key(ctx)),next,Integer.toString(ttl),clear?ctx.session():"");
        if(clear && previous==null) throw new Expired();
        if("".equals(previous)) throw new Replaced();
        if(previous!=null) {
            db.update("""
                UPDATE community_ai_action SET state='cancelled',params_json=NULL
                WHERE user_id=? AND login_hash=? AND session_id=? AND state='pending'
                """,actor().getId(),ctx.login(),decode(previous).sessionId());
        }
        return Map.of("sessionId",id,"channel",digest(key(ctx)),"ttlSeconds",ttl,"preference",preference(),"maxTurns",MAX_TURNS);
    }

    private String preference() {
        return db.queryForList("SELECT preference FROM community_ai_preference WHERE user_id=?",String.class,actor().getId())
            .stream().findFirst().orElse("");
    }

    String savePreference(Assistant.Context ctx,String value) {
        read(ctx);
        String clean=value.strip();
        check(clean.length()<=240 && !AgentTools.forbidden(clean),"请填写 240 字以内的个人兴趣或回答偏好");
        if(clean.isEmpty()) db.update("DELETE FROM community_ai_preference WHERE user_id=?",actor().getId());
        else db.update("""
            INSERT INTO community_ai_preference(user_id,preference) VALUES(?,?)
            ON DUPLICATE KEY UPDATE preference=VALUES(preference)
            """,actor().getId(),clean);
        return clean;
    }

    Snapshot read(Assistant.Context ctx) {
        String key=key(ctx);
        String raw=redis.opsForValue().get(key);
        State state=decode(raw);
        if(!ctx.session().equals(state.sessionId())) throw new Replaced();
        return new Snapshot(key,raw,new ArrayList<>(state.turns()),preference());
    }

    String playback(Assistant.Context ctx,String id) {
        State state=decode(redis.opsForValue().get(key(ctx)));
        if(!ctx.session().equals(state.sessionId())) throw new Replaced();
        require(!state.turns().isEmpty());
        Turn turn=state.turns().get(state.turns().size()-1);
        require(id.equals(turn.playbackId()) && turn.playableUntil()>System.currentTimeMillis());
        return turn.answer();
    }

    private void replace(Snapshot snapshot,String next) {
        Long changed=redis.execute(REPLACE,List.of(snapshot.key()),snapshot.original(),next,Integer.toString(ttl));
        if(!Long.valueOf(1).equals(changed)) throw new Expired();
    }

    static void append(List<Turn> turns,Turn turn) {
        turns.add(turn);
        while(turns.size()>MAX_TURNS) turns.remove(0);
    }

    Map<String,Object> remember(Assistant.Context ctx,Snapshot snapshot,String question,Assistant.Answer answer,
                               CommunityAgent.Result result) {
        var targets=new ArrayList<Target>();
        for(var item:result.items()) targets.add(new Target("活动",item.activity().id(),item.activity().title()));
        String kind=switch(result.scope()) {
            case "list_circles","list_joinable_circles","list_my_circles" -> "圈子";
            case "list_categories" -> "板块";
            case "list_activity_schedules" -> "活动";
            case "list_public_posts" -> "讨论";
            default -> "";
        };
        if(!kind.isEmpty()) for(var item:result.records()) targets.add(new Target(kind,item.id(),item.title()));
        // Preserve the order shown in the answer when it differs from card order.
        targets.sort(Comparator.comparingInt(t->{
            int pos=answer.reply().indexOf(t.title());
            return pos<0?Integer.MAX_VALUE:pos;
        }));
        var turns=snapshot.turns();
        String playbackId="answer".equals(answer.result()) && !answer.reply().isBlank()
            ? UUID.randomUUID().toString() : "";
        append(turns,new Turn(question,answer.reply(),targets,playbackId,System.currentTimeMillis()+300_000));
        replace(snapshot,encode(new State(ctx.session(),turns)));
        return playbackId.isEmpty() ? Map.of("turnCount",turns.size(),"ttlSeconds",ttl)
            : Map.of("turnCount",turns.size(),"ttlSeconds",ttl,"playbackId",playbackId);
    }
}
