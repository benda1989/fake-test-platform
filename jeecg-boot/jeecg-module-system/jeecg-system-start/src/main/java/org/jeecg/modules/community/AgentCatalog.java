package org.jeecg.modules.community;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import static org.jeecg.modules.community.Community.require;

/** Public MCP, permission-scoped queries and mutations share a closed set of tool names. */
final class AgentCatalog {
    enum Kind { mcp, detail, local, filtered, action, help }
    record Spec(Kind kind,String via,String api,String description) {}
    private final Map<String,Spec> specs;
    final List<String> planners=new ArrayList<>(), queries=new ArrayList<>();
    final Set<String> external=new LinkedHashSet<>();
    final String instructions;

    AgentCatalog(Path file) {
        try {
            specs=new ObjectMapper().readValue(file.toFile(),new TypeReference<LinkedHashMap<String,Spec>>(){});
        } catch(IOException e) { throw new IllegalStateException("无法加载助理工具目录",e); }
        var text=new StringBuilder();
        specs.forEach((name,spec)->{
            if(spec.kind()==Kind.mcp || spec.kind()==Kind.detail) external.add(name);
            if(spec.kind()==Kind.detail)return;
            if(spec.kind()==Kind.filtered) require(specs.get(spec.via()).kind()==Kind.mcp);
            if(spec.kind()!=Kind.action && spec.kind()!=Kind.help)queries.add(name);
            planners.add(name);
            text.append(name).append(" ").append(spec.description()).append("\n");
        });
        instructions=text.toString();
    }

    Spec get(String name) {
        require(specs.containsKey(name));
        return specs.get(name);
    }
}
