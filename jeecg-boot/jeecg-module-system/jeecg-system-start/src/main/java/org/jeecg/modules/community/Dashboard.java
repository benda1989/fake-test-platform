package org.jeecg.modules.community;

import java.util.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static org.jeecg.modules.community.Community.*;
import static org.jeecg.modules.community.AssistantActions.*;

@Service
public class Dashboard {
    public record Card(String id,String title,String source,Map<String,String> filters,int limit,boolean collapseWhenEmpty,boolean hidden){}
    public record Layout(int version,List<Card> cards){}
    private static final ObjectMapper JSON=new ObjectMapper();
    private static final Map<String,Set<String>> FIELDS=Map.of(
        "posts",Set.of("sort","scope","keyword","category","circle","circles","unanswered","createdWithinDays"),
        "activities",Set.of("sort","keyword","status","available","signed"),
        "issues",Set.of("sort","keyword","type","product","category","activity","tab"));
    private static final Map<String,Set<String>> SORTS=Map.of(
        "posts",Set.of("created","recent","replies","hot","likes"),
        "activities",Set.of("created","oldest","hot","likes"),
        "issues",Set.of("最近更新","最早更新","最新提交","最早提交"));
    final JdbcTemplate db;
    final Lists lists;
    @Value("${community.dashboard.enabled:true}") boolean enabled;
    Dashboard(JdbcTemplate db,Lists lists){this.db=db;this.lists=lists;}
    private static String json(Object data){
        try{return JSON.writeValueAsString(data);}catch(Exception e){throw new IllegalArgumentException("首页配置无效");}
    }
    private static <T> T parse(String value,Class<T> type){
        try{return JSON.readValue(value,type);}catch(Exception e){throw new IllegalArgumentException("首页配置无效");}
    }
    private Layout current(boolean previous){
        String column=previous?"previous":"cards";
        var rows=db.query("SELECT version,"+column+" FROM community_dashboard WHERE user_id=?",
          (rs,n)->new Layout(rs.getInt(1),rs.getString(2)==null?List.of():Arrays.asList(parse(rs.getString(2),Card[].class))),actor().getId());
        return rows.isEmpty()?new Layout(0,List.of()):rows.get(0);
    }
    private void validate(Layout layout){
        check(enabled,"首页定制已停用");
        check(layout.cards!=null&&layout.cards.size()<=6,"最多添加六张卡片");
        Set<String> ids=new HashSet<>();
        for(Card c:layout.cards){
            check(c!=null&&ids.add(text(c.id,64))&&Set.of(3,5,10).contains(c.limit),"请检查卡片编号和条数");
            text(c.title,40);
            check(c.filters!=null&&c.source!=null&&FIELDS.containsKey(c.source)&&FIELDS.get(c.source).containsAll(c.filters.keySet()),"不支持的卡片来源或条件");
            c.filters.forEach((key,value)->{
                text(value,200);
                switch(key){
                    case "sort" -> check(SORTS.get(c.source).contains(value),"排序不支持");
                    case "tab" -> choice(value,"全部","待我补充","待处理","处理中","已解决","已关闭");
                    case "status" -> choice(value,"发布","待测试","进行中","结束","active");
                    case "scope" -> choice(value,"joined","mine","private","public");
                    case "unanswered","available","signed" -> choice(value,"true");
                    case "createdWithinDays" -> check(value.matches("[1-9][0-9]{0,2}")&&Integer.parseInt(value)<=365,"时间范围为 1 至 365 天");
                    case "circle","category","activity" -> check(value.matches("[1-9][0-9]{0,17}"),"编号无效");
                    case "circles" -> check(value.matches("[1-9][0-9]{0,17}(,[1-9][0-9]{0,17}){0,29}"),"请选择有效圈子");
                    case "type" -> choice(value,"产品问题","改进建议","测试反馈");
                }
            });
        }
    }
    private void source(Card c){
        var f=c.filters;
        if(!c.source.equals("posts"))return;
        if(f.containsKey("category"))check(!db.queryForList("SELECT id FROM community_category WHERE status=1 AND del_flag=0 AND id=?",f.get("category")).isEmpty(),"板块不可用，请调整来源");
        for(String key:List.of("circle","circles"))if(f.containsKey(key))for(String id:f.get(key).split(","))
            check(!db.queryForList("""
                SELECT g.id FROM community_circle g JOIN community_circle_member m ON m.circle_id=g.id
                WHERE g.status=1 AND g.del_flag=0 AND g.id=? AND m.user_id=? AND m.status=1
                """,id,me()).isEmpty(),"圈子不可用，请调整来源");
    }
    Map<String,Object> render(Layout layout,boolean preview){
        var cards=new ArrayList<Map<String,Object>>();
        var cache=new HashMap<Map<String,String>,Object>();
        for(Card c:layout.cards){
            Map<String,Object> card=new LinkedHashMap<>();
            card.put("rule",c);
            cards.add(card);
            if(c.hidden&&!preview)continue;
            var query=new HashMap<>(c.filters);
            query.put("size",""+c.limit);
            query.put("source",c.source);
            try{
                source(c);
                var items=cache.computeIfAbsent(query,k->lists.page(c.source,k,Lists.Scope.PERSONAL).get("items"));
                card.put("items",items);
            }catch(IllegalArgumentException|Denied e){
                if(preview)throw e;
                card.put("error",e.getMessage());
            }
        }
        return Map.of("cards",cards,"version",layout.version,"enabled",enabled,"undo",!db.queryForList("SELECT 1 FROM community_dashboard WHERE user_id=? AND previous IS NOT NULL",actor().getId()).isEmpty());
    }
    public Map<String,Object> home(){return render(enabled?current(false):new Layout(0,List.of()),false);}
    public Object preview(Layout layout){validate(layout);return render(layout,true);}

    @Transactional
    public void save(Layout layout,boolean undo){
        String id=actor().getId();
        db.update("INSERT IGNORE INTO community_dashboard(user_id,cards) VALUES(?,JSON_ARRAY())",id);
        var row=db.queryForMap("SELECT version,previous IS NOT NULL can_undo FROM community_dashboard WHERE user_id=? FOR UPDATE",id);
        check(row.get("version").equals(layout.version),"首页已在别处修改，请刷新核对后再保存");
        if(undo){
            check(((Number)row.get("can_undo")).intValue()==1,"没有可撤销的操作");
            layout=current(true);
        }
        validate(layout);
        var old=current(false).cards;
        for(Card c:layout.cards)if(!old.contains(c))source(c);
        db.update("UPDATE community_dashboard SET previous=?,cards=?,version=version+1 WHERE user_id=?",undo?null:json(old),json(layout.cards),id);
    }

    // The assistant stores rules only. Matching titles in the preview are never replayed as authorization.
    Draft prepare(List<CardPlanner.Change> changes,Assistant.Context context){
        Layout before=current(false);
        List<Card> cards=new ArrayList<>(before.cards);
        String title="更新个人首页";
        for(var change:changes){
            var op=change.op();
            if(op.equals("reset")){
                check(changes.size()==1,"恢复默认请单独操作");
                cards.clear();
                continue;
            }
            Card old=null;
            int index=cards.size();
            if(!op.equals("add")){
                List<Card> matches;
                if(change.target().equals("recent")){
                    var recent=db.queryForList("""
                        SELECT receipt FROM community_ai_action WHERE user_id=? AND session_id=? AND login_hash=?
                        AND tool_name='dashboard' AND state='done' ORDER BY create_time DESC LIMIT 1
                        """,String.class,actor().getId(),context.session(),context.login());
                    String last=recent.isEmpty()?"":com.alibaba.fastjson.JSON.parseObject(recent.get(0)).getJSONObject("data").getString("objectId");
                    matches=cards.stream().filter(c->c.id.equals(last)).toList();
                }else matches=cards.stream().filter(c->c.title.equals(change.target())).toList();
                check(matches.size()==1,"请指定唯一的卡片标题，重名卡片可从编辑首页选择。");
                old=matches.get(0);
                index=cards.indexOf(old);
                cards.remove(index);
                if(op.equals("remove"))continue;
            }
            String kind=old==null?change.source():old.source;
            check(FIELDS.containsKey(kind),"请选择讨论、测试活动或我的反馈");
            var f=new LinkedHashMap<String,String>();
            if(old!=null)f.putAll(old.filters);
            if(!change.keyword().isBlank())f.put("keyword",change.keyword());
            if(!change.sort().isEmpty())f.put("sort",change.sort());
            if(!change.days().isEmpty())f.put("createdWithinDays",change.days());
            for(String flag:change.flags())switch(flag){
                case "joined" -> f.put("scope","joined");
                case "waiting" -> f.put("tab","待我补充");
                case "unanswered","available","signed" -> f.put(flag,"true");
            }
            if(!change.category().isBlank()){
                var ids=db.queryForList("SELECT id FROM community_category WHERE status=1 AND del_flag=0 AND name=?",String.class,change.category());
                check(ids.size()==1,"请提供唯一的完整板块名称");
                f.put("category",ids.get(0));
            }
            if(!change.circle().isBlank()){
                var ids=db.queryForList("SELECT id FROM community_circle WHERE status=1 AND del_flag=0 AND name=?",String.class,change.circle());
                check(ids.size()==1,"请提供完整的已加入圈子名称");
                f.put("scope","joined");
                f.put("circles",ids.get(0));
            }
            String name=switch(kind){
                case "issues" -> "我的反馈";
                case "activities" -> "测试活动";
                default -> f.containsKey("unanswered")?"求助":f.containsKey("scope")?"圈子动态":"讨论";
            };
            int limit=change.limit().isEmpty()?(old==null?5:old.limit):Integer.parseInt(change.limit());
            String id=old==null?UUID.randomUUID().toString().replace("-",""):old.id;
            boolean hidden=op.equals("hide")||old!=null&&old.hidden&&!op.equals("show");
            var next=new Card(id,old==null?f.getOrDefault("keyword","")+name:old.title,kind,f,limit,
                change.flags().contains("collapse")||old!=null&&old.collapseWhenEmpty,hidden);
            index=switch(op){
                case "top" -> 0;
                case "up" -> Math.max(0,index-1);
                case "down" -> Math.min(cards.size(),index+1);
                case "last" -> cards.size();
                default -> change.flags().contains("pin")?0:index;
            };
            cards.add(index,next);
        }
        Layout proposed=new Layout(before.version,cards);
        validate(proposed);
        var view=render(proposed,true);
        var lines=new ArrayList<String>();
        int n=0;
        for(Object obj:(List<?>)view.get("cards")){
            Map<?,?> row=(Map<?,?>)obj;
            Card c=(Card)row.get("rule");
            var examples=((List<?>)row.get("items")).stream().limit(3).map(i->String.valueOf(((Map<?,?>)i).get("title"))).toList();
            lines.add(++n+" · "+c.title+" · "+(c.hidden?"隐藏":c.limit+" 条")+" · "+describe(c)+" · "+(examples.isEmpty()?"暂无匹配":String.join("、",examples)));
        }
        String change="原有 "+before.cards.size()+" 张，保存后 "+cards.size()+" 张\n"+String.join("\n",lines);
        return new Draft(Map.of("title",title,"change",change,"layout",json(proposed)),digest(json(before)));
    }
    private static String describe(Card c){
        var filters=new LinkedHashMap<>(c.filters);
        String sort=filters.remove("sort");
        String order=switch(sort==null?"":sort){
            case "hot" -> "最热（近 7 天）";
            case "likes" -> "点赞最多";
            case "recent" -> "最近回复优先";
            case "replies" -> "回复最多优先";
            case "oldest" -> "最早发布优先";
            case "created" -> "最新创建优先";
            case "" -> c.source.equals("issues")?"最近更新优先":"最新发布优先";
            default -> sort;
        };
        String s=filters.toString();
        String[][] names={{"scope=joined","我加入的圈子"},{"unanswered=true","无回复"},{"available=true","可报名"},{"createdWithinDays=","最近天数 "},{"sort=hot","最热（近 7 天）"},{"sort=likes","点赞最多"},{"sort=recent","最近回复"},{"keyword=","关键词 "},{"tab=","待办 "}};
        for(String[] pair:names)s=s.replace(pair[0],pair[1]);
        return s.equals("{}")?order:s.substring(1,s.length()-1)+" · "+order;
    }
    Receipt commit(Map<String,String> fields,String target){
        Layout proposed=parse(fields.get("layout"),Layout.class);
        var before=current(false);
        check(target.equals(digest(json(before))),"首页已变更，请重新预览");
        save(proposed,false);
        String id=proposed.cards.stream().filter(c->!before.cards.contains(c)).map(Card::id).findFirst().orElse("首页");
        return new Receipt("已更新我的首页，可在首页撤销。",id,"已保存");
    }
}
