package org.jeecg.modules.community;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.*;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static org.jeecg.modules.community.Community.*;

/** Export a consistent snapshot without keeping the full result or attachment bytes in memory. */
@Service
public class IssueExport {
    private final Lists lists;
    private final Community service;
    IssueExport(Lists lists,Community service){this.lists=lists;this.service=service;}

    @Transactional(readOnly=true)
    public void write(Map<String,String> query,HttpServletResponse response)throws IOException{
        require(can("issue:export"));
        var options=new HashMap<>(query);
        options.keySet().retainAll(Set.of("keyword","type","product","category","activity","tab","sort","author","from","to","fallback"));
        options.put("export","true");
        options.put("size","500");
        Map<String,String> products=new HashMap<>();
        for(var p:service.products())products.put(p.get("code").toString(),p.get("name").toString());
        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("Content-Disposition","attachment; filename=issues.json");
        response.setHeader("Cache-Control","no-store");
        var mapper=new ObjectMapper();
        try(var out=mapper.getFactory().createGenerator(response.getOutputStream())){
            out.writeStartArray();
            for(int page=1;;page++){
                options.put("page",String.valueOf(page));
                var batch=lists.page("issues",options,Lists.Scope.MANAGEMENT);
                @SuppressWarnings("unchecked")
                var items=(List<Map<String,Object>>)batch.get("items");
                var attachments=new HashMap<String,Map<String,Object>>();
                if(!items.isEmpty()){
                    var ids=items.stream().map(i->i.get("id")).toArray();
                    for(var f:service.jdbc().queryForList("SELECT id,filename,mime,size_bytes,object_id FROM community_file WHERE kind='issue' AND object_id IN ("+
                            String.join(",",Collections.nCopies(ids.length,"?"))+")",ids))
                        attachments.put(f.get("object_id")+":"+f.get("id"),Map.of("文件名",f.get("filename"),"字节数",f.get("size_bytes"),"格式",f.get("mime")));
                }
                for(var item:items){
                    var files=new ArrayList<>();
                    for(String id:Objects.toString(item.get("attachment_ids"),"").split(",")){
                        var file=attachments.get(item.get("id")+":"+id);
                        if(file!=null)files.add(file);
                    }
                    Map<String,Object> record=new LinkedHashMap<>();
                    String[] labels={"编号","标题","提交人","类型","板块","产品","产品编码","产品版本","确认人","确认时间","活动","状态","待办方","最近动作","最近更新","内容"};
                    String[] keys={"id","title","create_by","type","category","product_ref","product_code","product_version","product_confirmed_by","product_confirmed_at","activity","status","next_actor","last_action","updated","content"};
                    for(int k=0;k<keys.length;k++){
                        Object value=item.get(keys[k]);
                        record.put(labels[k],value instanceof java.time.temporal.TemporalAccessor||value instanceof Date?value.toString().replace('T',' '):value);
                    }
                    String name=products.getOrDefault(item.get("product_code"),Objects.toString(item.get("product_ref"),""));
                    String version=Objects.toString(item.get("product_version"),"");
                    record.put("产品关联",name.isEmpty()?"未关联":name+(version.isEmpty()?"":" · "+version)+(item.get("product_code")==null?" · 待核对":""));
                    record.put("附件",files);
                    mapper.writeValue(out,record);
                }
                if(!batch.containsKey("cursor"))break;
            }
            out.writeEndArray();
        }
    }
}
