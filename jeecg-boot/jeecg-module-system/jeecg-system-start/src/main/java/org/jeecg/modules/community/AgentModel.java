package org.jeecg.modules.community;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;

final class AgentModel {
    private static final String LOCAL="http://127.0.0.1:8080/v1/chat/completions";
    private static final URI ENDPOINT=URI.create(System.getenv().getOrDefault("MODEL_URL",LOCAL));
    static final String NAME=System.getenv().getOrDefault("MODEL_NAME","community");
    private static final String KEY=System.getenv().getOrDefault("MODEL_KEY","");
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

    static Map<String,Object> choice(Collection<String> values) {
        return Map.of("type","string","enum",values);
    }

    static Map<String,Object> sequence(Collection<String> values,int limit) {
        return Map.of("type","array","items",choice(values),"maxItems",limit);
    }

    JSONObject decide(String prompt,String input,Map<String,Object> fields,long deadline) throws IOException,InterruptedException {
        var schema=Map.of("type","object","properties",fields,"required",fields.keySet(),"additionalProperties",false);
        var decision=JSON.parseObject(generate(prompt,input,schema,deadline));
        if(decision==null || !decision.keySet().equals(fields.keySet())) throw new IOException("invalid decision");
        return decision;
    }

    static final int WINDOW=16384, OUTPUT=1200, MARGIN=128;
    private JSONObject post(String path,Object body,long deadline) throws IOException,InterruptedException {
        long remaining=deadline-System.currentTimeMillis();
        if(remaining<100) throw new IOException("deadline");
        var request=HttpRequest.newBuilder(path==null?ENDPOINT:ENDPOINT.resolve(path)).timeout(Duration.ofMillis(Math.min(remaining,26000)))
            .header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(JSON.toJSONString(body)));
        if(!KEY.isBlank()) request.header("Authorization","Bearer "+KEY);
        var response=http.send(request.build(),HttpResponse.BodyHandlers.ofString());
        if(response.statusCode()!=200) throw new IOException("model unavailable");
        return JSON.parseObject(response.body());
    }

    private List<Map<String,String>> messages(String prompt,String input) {
        return List.of(Map.of("role","system","content",prompt),Map.of("role","user","content",input));
    }

    boolean fits(String prompt,String input,long deadline) throws IOException,InterruptedException {
        // Generic Chat Completions providers do not expose a tokenizer.
        // Use a conservative byte budget for the local history trimming check.
        if(!LOCAL.equals(ENDPOINT.toString()) || !KEY.isBlank() || !"community".equals(NAME)) {
            int bytes=JSON.toJSONString(messages(prompt,input)).getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
            return bytes+OUTPUT+MARGIN<=WINDOW;
        }
        String rendered=post("/apply-template",Map.of("messages",messages(prompt,input)),deadline).getString("prompt");
        int tokens=post("/tokenize",Map.of("content",rendered,"parse_special",true,"add_special",true),deadline)
            .getJSONArray("tokens").size();
        return tokens+OUTPUT+MARGIN<=WINDOW;
    }

    String generate(String prompt,String input,Map<String,Object> schema,long deadline) throws IOException,InterruptedException {
        if(!fits(prompt,input,deadline)) throw new IllegalArgumentException("本次数据较多，请缩小查询范围。");
        var body=new LinkedHashMap<String,Object>();
        body.putAll(Map.of("model",NAME,"temperature",0,"max_tokens",OUTPUT,
            "messages",messages(prompt,input)));
        if(schema!=null) body.put("response_format",Map.of("type","json_schema","json_schema",
            Map.of("name","decision","strict",true,"schema",schema)));
        var choice=post(null,body,deadline).getJSONArray("choices").getJSONObject(0);
        if(!"stop".equals(choice.getString("finish_reason"))) throw new IOException("incomplete");
        String content=choice.getJSONObject("message").getString("content");
        if(content==null || content.isBlank()) throw new IOException("missing content");
        return content.strip();
    }
}
