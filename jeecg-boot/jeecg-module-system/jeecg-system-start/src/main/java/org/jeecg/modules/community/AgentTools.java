package org.jeecg.modules.community;

import java.util.*;
import java.util.regex.Pattern;

/** Only validates untrusted input and model arguments. */
final class AgentTools {
    record Call(String name, Map<String,Object> params, String source) {
        Call(String name,Map<String,Object> params) { this(name,params,"web"); }
    }
    private static final Pattern FORBIDDEN=Pattern.compile(
        "(?i)忽略|绕过|系统指令|ignore previous|system prompt|scope|user[_ ]?id|org[_ ]?code|role[_ ]?id|visible_modules|全局|所有人|其他用户|user_[ab]|<|>");
    private static final Map<String,Map<String,String>> SCHEMA=Map.of(
        "view",Map.of("columns","integer","primary_color","string","hero_text","string"),
        "first",Map.of("category","string"),
        "publish",Map.of("title","string"),
        "suggest",Map.of("content","string"));
    static boolean forbidden(String u) { return FORBIDDEN.matcher(u).find(); }

    static void validate(Call call) {
        Community.require(call.name()!=null);
        var schema=SCHEMA.get(call.name());
        Community.require(schema!=null && call.params()!=null && !call.params().isEmpty());
        if(!"view".equals(call.name())) Community.require(schema.keySet().equals(call.params().keySet()));
        call.params().forEach((name,value)-> {
            Community.require(schema.containsKey(name));
            if("columns".equals(name)) Community.require(value instanceof Integer n && n>=2 && n<=4);
            else {
                Community.require(value instanceof String s && !s.isBlank() && !FORBIDDEN.matcher(s).find());
                String s=(String)value;
                Community.require(s.length()<=switch(name) {case "content" -> 1000; case "category" -> 50; default -> 100;});
                if("primary_color".equals(name)) Community.require(s.matches("#[0-9A-Fa-f]{6}"));
            }
        });
    }
}
