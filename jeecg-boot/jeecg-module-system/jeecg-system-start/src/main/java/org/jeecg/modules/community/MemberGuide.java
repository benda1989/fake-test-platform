package org.jeecg.modules.community;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/** Read only the member-facing guide. Other project documents are never passed to the model. */
final class MemberGuide {
    private static final Map<String,Pattern> TOPICS = Map.of(
        "修改资料", Pattern.compile("资料|个人信息|邮箱|昵称|头像"),
        "查看成长", Pattern.compile("荣耀|成长经验|活跃称号|活跃天数|升级|等级"),
        "查报名进度", Pattern.compile("报名.{0,8}(进度|状态|结果|记录|通过|审核|成功)|我的报名|查.{0,5}报名"),
        "补充反馈", Pattern.compile("反馈|待我补充|补充信息|问题与建议|发送跟进")
    );
    private final Map<String,String> sections = new LinkedHashMap<>();

    MemberGuide(Path file) {
        if(!Files.isRegularFile(file)) return;
        try {
            for(String section:Files.readString(file).split("(?m)^## ")) {
                String[] pair=section.strip().split("\\R",2);
                if(pair.length==2 && TOPICS.containsKey(pair[0]) && pair[1].length()<=1500)
                    sections.put(pair[0],pair[1].strip());
            }
        } catch(IOException e) {
            System.getLogger(MemberGuide.class.getName()).log(System.Logger.Level.WARNING,"成员指南读取失败");
        }
    }

    Map<String,String> find(String input) {
        var matches=new LinkedHashMap<String,String>();
        for(var entry:sections.entrySet()) {
            if(TOPICS.get(entry.getKey()).matcher(input).find()) matches.put(entry.getKey(),entry.getValue());
            if(matches.size()==3) break;
        }
        return matches;
    }
}
