package org.jeecg.modules.community;

import java.util.*;
import static org.jeecg.modules.community.AgentModel.*;
import static org.jeecg.modules.community.Community.*;

/** Model-only interpretation. IDs, visibility, version and mutations are owned by Dashboard. */
final class CardPlanner {
    private static final List<String> OPS=List.of("add","edit","remove","hide","show","top","up","down","last","reset","clarify");
    private static final List<String> FLAGS=List.of("joined","unanswered","available","signed","waiting","collapse","pin");
    record Change(String op,String target,String source,String keyword,String circle,String category,
                  String sort,String days,String limit,List<String> flags) {}
    private static final String GUIDE="""
        将当前用户要求转换成个人首页卡片操作 changes 数组。每个来源各一项，按提到的顺序。没有明说的字段填空串或空数组。
        op: add 新增或在首页放内容，edit 改现有卡片，remove 删除，hide 隐藏，show 显示，top 置顶，up 上移，down 下移，last 放最后，reset 恢复默认，clarify 歧义或无法支持的条件。
        target 仅修改现有卡片时逐字填标题；指代上次确认的卡片填 recent。source: posts 讨论/圈子动态，activities 活动，issues 我的反馈。
        keyword 仅提取用户明确的内容检索词原文，不含引号。circle、category 仅填用户点名的具体圈子名、板块名；“我加入的圈子”只在 flags 选 joined。
        sort: hot 最热最火，likes 点赞最多，recent 最近回复，created 最新发布，replies 回复最多，oldest 最早发布。days 仅帖子发布时间范围，最近一周=7，数字天数原样；limit 为条数，三五十转换数字。
        flags 可含 joined 已加圈子，unanswered 无人回复，available 可报名，signed 已报名，waiting 待我补充，collapse 空时折叠，pin 放最前面。
        例：圈内最热的5条帖子和点赞最多的3个可报名活动，要两项。第一项 posts hot joined 5，第二项 activities likes available 3。
        数字不能遗漏。例「过去 14 天内提到“安装”且还没有回复的圈内讨论，最新优先，最多 3 条」输出
        {"changes":[{"op":"add","target":"","source":"posts","keyword":"安装","circle":"","category":"","sort":"created","days":"14","limit":"3","flags":["joined","unanswered"]}]}
        不支持未读、上次离开、截止时间等条件，遇到这些条件选 clarify。不得输出用户身份、编号或其他命令。
        """;
    static List<Change> plan(AgentModel model,String text,long deadline) throws Exception {
        var fields=new LinkedHashMap<String,Object>();
        fields.put("op",choice(OPS));
        fields.put("target",Map.of("type","string"));
        fields.put("source",choice(List.of("posts","activities","issues","")));
        for(String key:List.of("keyword","circle","category"))fields.put(key,Map.of("type","string"));
        fields.put("sort",choice(List.of("","hot","likes","recent","created","replies","oldest")));
        fields.put("days",Map.of("type","string","pattern","^[0-9]{0,3}$"));
        fields.put("limit",choice(List.of("","3","5","10")));
        fields.put("flags",sequence(FLAGS,8));
        var item=Map.of("type","object","properties",fields,"required",fields.keySet(),"additionalProperties",false);
        var answer=model.decide(GUIDE,text,Map.of("changes",Map.of("type","array","items",item,"maxItems",6)),deadline);
        var array=answer.getJSONArray("changes");
        check(array!=null&&!array.isEmpty()&&array.size()<=6,"请说明要如何调整首页卡片。");
        var changes=new ArrayList<Change>();
        for(int i=0;i<array.size();i++){
            var row=array.getJSONObject(i);
            require(row.keySet().equals(fields.keySet()));
            for(String key:fields.keySet()) if(!key.equals("flags"))require(row.get(key) instanceof String);
            String op=row.getString("op");
            require(OPS.contains(op));
            check(!op.equals("clarify"),"请说明卡片来源和可用的筛选条件。");
            var flags=CommunityAgent.validateList(row,"flags",FLAGS,8);
            for(String k:List.of("target","keyword","circle","category")){
                String arg=row.getString(k);
                require(arg.length()<=100 && (text.contains(arg) || k.equals("target") && arg.equals("recent")));
            }
            changes.add(new Change(op,row.getString("target"),row.getString("source"),row.getString("keyword"),
                row.getString("circle"),row.getString("category"),row.getString("sort"),row.getString("days"),row.getString("limit"),flags));
        }
        return changes;
    }
}
