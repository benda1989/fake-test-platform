package org.jeecg.modules.community;

import java.util.*;
import java.io.*;
import java.net.URI;
import java.awt.image.BufferedImage;
import java.time.*;
import javax.imageio.ImageIO;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Value;
import static org.jeecg.modules.community.Community.*;
import static org.jeecg.modules.community.Administration.*;

@Service
public class Site {
    private final JdbcTemplate db;
    private static final ObjectMapper JSON=new ObjectMapper();
    @Value("${community.banner.hosts:}") String allowed;
    Site(JdbcTemplate db){this.db=db;}
    public record FooterLink(String label,String href,boolean newTab){}
    public record Block(String key,boolean visible,boolean full,int count,String id,String title,String color,
                        String size,Boolean wide,Map<String,String> filters,Map<String,String> display,List<FooterLink> links){
        public Block {
            // Old versions used key as identity and ignored the Banner count.
            if(id==null){
                id=key;
                if("banner".equals(key)&&count==1)count=10;
            }
            if(title==null)title="";
            if(color==null)color="";
            if(size==null)size="medium";
            if(wide==null)wide=false;
            if(filters==null)filters=Map.of();
            if("activities".equals(key)&&("结束".equals(filters.get("status"))||"草稿".equals(filters.get("status")))){
                filters=new java.util.LinkedHashMap<>(filters);
                filters.remove("status");
            }
            if(display==null)display=Map.of();
            if(links==null)links=List.of();
        }
        Block(String key,boolean visible,boolean full,int count){
            this(key,visible,full,count,key,"","","medium",false,Map.of(),Map.of(),List.of());
        }
    }
    public record Banner(String image,String alt,String href,boolean enabled,String start,String end,String group){
        public Banner { if(group==null)group=""; }
    }
    private static final Map<String,Set<String>> SORTS=Map.of(
        "categories",Set.of("created","oldest"),
        "posts",Set.of("recent","replies","likes","hot","oldest"),
        "circles",Set.of("created","members","oldest","likes","hot"),
        "activities",Set.of("oldest","likes","hot"),
        "banner",Set.of("reverse"),"cards",Set.of(),"foot",Set.of());
    private void checkBlock(Block m){
        check(m!=null&&m.key!=null&&SORTS.containsKey(m.key),"未知的首页组件");
        check(m.id.matches("[A-Za-z0-9_-]{1,64}"),"组件编号无效");
        check(m.title.length()<=40&&m.count>=1&&m.count<=("banner".equals(m.key)?10:30),"请检查组件标题和展示数量");
        check(m.color.isEmpty()||m.color.matches("#[a-fA-F0-9]{6}"),"组件颜色无效");
        choice(m.size,"small","medium","large");
        boolean posts=m.key.equals("posts"), circles=m.key.equals("circles");
        boolean banner=m.key.equals("banner"), foot=m.key.equals("foot"), list=!banner&&!foot&&!m.key.equals("cards");
        check(foot||m.links.isEmpty(),"仅页脚可设置友情链接");
        if(foot){
            check(m.links.size()<=20,"每个页脚最多添加 20 个链接");
            for(var item:m.links){
                check(item!=null,"请检查页脚链接");
                text(item.label,60);
                String href=text(item.href,500);
                check(href.equals(item.href),"请去掉页脚链接首尾的空格");
                if(!href.matches("/?#(home|posts|posts/[1-9][0-9]{0,17}|activities|categories|circles|issues|profile|signups|my-issues|my-posts|my-circles|interactions)")){
                    link(href,false);
                }
            }
            check(m.filters.isEmpty(),"页脚不支持内容筛选");
            filing(m.display.get("icp"),m.display.get("icpUrl"));
            filing(m.display.get("police"),m.display.get("policeUrl"));
        }
        for(var entry:m.display.entrySet()){
            String v=entry.getValue();
            check(v!=null&&switch(entry.getKey()){
                case "audience" -> !m.key.equals("cards")&&Set.of("guest","member").contains(v);
                case "subtitle" -> (banner||list||foot)&&v.length()<=140;
                case "icp","icpUrl","police","policeUrl" -> foot;
                case "copyright" -> foot&&v.length()<=300;
                case "linkLabel" -> foot&&v.length()<=30;
                case "linkLayout" -> foot&&Set.of("horizontal","vertical").contains(v);
                case "separator" -> foot&&Set.of("bar","dot","space").contains(v);
                case "align" -> foot&&Set.of("left","right","center").contains(v);
                case "more" -> list&&v.length()<=16;
                case "empty" -> list&&v.length()<=60;
                case "hideMore","hideEmpty","hideSummary","hideMeta" -> list&&v.equals("true");
                case "layout" -> list&&Set.of("grid","list").contains(v);
                case "fit" -> banner&&v.equals("contain");
                case "interval" -> banner&&Set.of("3","5","8").contains(v);
                case "button" -> banner&&v.length()<=22;
                case "destination" -> banner&&internal(v);
                case "hideSecondary" -> banner&&v.equals("true");
                default -> false;
            },"请检查组件展示选项");
        }
        for(var entry:m.filters.entrySet()){
            String v=entry.getValue();
            check(v!=null&&switch(entry.getKey()){
                case "sort" -> SORTS.get(m.key).contains(v);
                case "keyword" -> !Set.of("cards","banner").contains(m.key)&&v.length()<=60;
                case "createdWithinDays" -> !Set.of("cards","banner").contains(m.key)&&v.matches("[1-9][0-9]{0,2}")&&Integer.parseInt(v)<=365;
                case "category","circle" -> posts&&v.matches("[1-9][0-9]{0,17}");
                case "scope" -> posts&&Set.of("public","joined").contains(v);
                case "unanswered" -> posts&&v.equals("true");
                case "tag","scene" -> circles&&v.length()<=40;
                case "status" -> m.key.equals("activities")&&Set.of("active","发布","待测试","进行中","all").contains(v);
                case "group" -> m.key.equals("banner")&&v.length()<=30;
                default -> false;
            },"请检查组件的筛选条件与排序");
        }
        check(!("public".equals(m.filters.get("scope"))&&m.filters.containsKey("circle")),"公开讨论不能指定圈子");
    }
    public record Config(String primary_color,int columns,String hero_text,String subtitle,String button,String destination,
                  String icp,String icpUrl,String police,String policeUrl,List<Block> modules,List<Banner> banners){
        public Config {
            // Migrate published versions, drafts and rollbacks on read, without rewriting history.
            var legacy=new LinkedHashMap<String,String>();
            if(icp!=null&&!icp.isBlank())legacy.put("icp",icp);
            if(icpUrl!=null&&!icpUrl.isBlank())legacy.put("icpUrl",icpUrl);
            if(police!=null&&!police.isBlank())legacy.put("police",police);
            if(policeUrl!=null&&!policeUrl.isBlank())legacy.put("policeUrl",policeUrl);
            if(modules!=null&&!legacy.isEmpty()){
                modules=new ArrayList<>(modules);
                var ids=new HashSet<String>();
                for(var block:modules)if(block!=null)ids.add(block.id);
                String id="foot";
                for(int n=1;ids.contains(id);n++)id="foot-"+n;
                modules.add(new Block("foot",true,true,1,id,"","","medium",false,Map.of(),legacy,List.of()));
            }
            icp=icpUrl=police=policeUrl="";
        }
    }
    public record Change(int version,Config config,Long source){}
    static final Config DEFAULT=new Config("#087C72",2,"好想法，从一次交流开始","分享使用经验，参与产品测试，让每一条建议都有回音。",
        "发布讨论","#compose","","","","",List.of(new Block("banner",true,true,10),new Block("cards",true,true,6),
        new Block("categories",true,true,20),new Block("posts",true,false,5),new Block("activities",true,false,3)),List.of());
    private static Config parse(String raw){
        try{return JSON.readValue(raw,Config.class);}catch(Exception ex){throw new IllegalArgumentException("站点版本读取失败");}
    }
    static boolean internal(String url){
        return url!=null && url.matches("/?#(home|compose|posts|posts/[1-9][0-9]{0,17}|activities|activities/[1-9][0-9]{0,17}|categories|circles|issues|profile|signups)");
    }
    private void link(String url,boolean banner){
        if(banner && (url==null||url.isBlank()||internal(url)))return;
        URI uri;
        try{uri=URI.create(text(url,500));}catch(Exception ex){throw new IllegalArgumentException("请检查链接");}
        check(uri.getHost()!=null&&"https".equals(uri.getScheme())&&uri.getUserInfo()==null&&uri.getPort()==-1,"请填写有效的 HTTPS 链接");
        if(banner)check(Arrays.stream(allowed.split(",")).anyMatch(h->h.strip().equalsIgnoreCase(uri.getHost())),"该外部域名未开放");
    }
    private void filing(String number,String url){
        if(optional(number,80)==null)check(optional(url,500)==null,"请同时填写备案号和查询链接");
        else link(url,false);
    }
    private static Instant instant(String value){
        try{return value==null||value.isBlank()?null:Instant.parse(value);}
        catch(Exception e){throw new IllegalArgumentException("请检查上下线时间");}
    }
    private static boolean active(Banner b,Instant now){
        Instant start=instant(b.start),end=instant(b.end);
        return b.enabled&&(start==null||!now.isBefore(start))&&(end==null||now.isBefore(end));
    }
    private void checkConfig(Config c){
        check(c!=null&&c.primary_color!=null&&c.primary_color.matches("#[a-fA-F0-9]{6}")&&c.columns>=1&&c.columns<=3,"请选择主色和 1 至 3 列布局");
        text(c.hero_text,64);text(c.subtitle,140);text(c.button,22);
        check(internal(c.destination),"请选择站内按钮目标");
        check(c.modules!=null&&c.modules.size()<=21,"最多添加 20 个首页组件和一个额外页脚");
        check(c.modules.size()<=20||c.modules.stream().anyMatch(m->m!=null&&"foot".equals(m.key)),"最多添加 20 个首页组件");
        var ids=new HashSet<String>();
        boolean cards=false;
        for(var m:c.modules){
            checkBlock(m);
            check(ids.add(m.id),"组件编号重复");
            if(m.key.equals("cards")){
                check(!cards,"个人卡片区只能添加一次");
                cards=true;
            }
        }
        for(String audience:List.of("guest","member")){
            check(c.modules.stream().anyMatch(m->m.visible&&!Set.of("cards","foot").contains(m.key)&&audience.equals(m.display.getOrDefault("audience",audience))),
                "访客和登录成员均需至少一个可见的公共组件");
        }
        check(c.banners!=null&&c.banners.size()<=10,"最多添加 10 张横幅");
        for(var b:c.banners){
            check(b!=null&&b.image!=null&&!db.queryForList("SELECT 1 FROM community_site_image WHERE id=?",b.image).isEmpty(),"请先上传横幅");
            text(b.alt,100);link(b.href,true);
            check(b.group.length()<=30,"横幅分组最多 30 字");
            Instant start=instant(b.start),end=instant(b.end);
            check(start==null||end==null||start.isBefore(end),"下线时间应晚于上线时间");
        }
    }
    private Config at(long id){
        if(id==0)return DEFAULT;
        var rows=db.queryForList(id<0?"SELECT config FROM community_site_draft WHERE id=1":"SELECT config FROM community_site WHERE id=?",
            String.class,id<0?new Object[0]:new Object[]{id});
        check(!rows.isEmpty(),"请先保存草稿或选择有效版本");
        return parse(rows.get(0));
    }
    private volatile Config lastGood=DEFAULT;
    private Config latest(){
        try{
            for(String row:db.queryForList("SELECT config FROM community_site ORDER BY id DESC LIMIT 5",String.class)){
                try{
                    var c=parse(row);
                    checkConfig(c);
                    lastGood=c;
                    return c;
                }catch(IllegalArgumentException invalid){/* try previous version */}
            }
        }catch(org.springframework.dao.DataAccessException unavailable){return lastGood;}
        return DEFAULT;
    }
    private Config projection(Config c){
        var now=Instant.now();
        // Preserve library order, exposing only images selected by visible widgets.
        var active=c.banners.stream().filter(b->active(b,now)).toList();
        var selected=new BitSet();
        for(var m:c.modules){
            if(!m.visible||!m.key.equals("banner"))continue;
            String group=m.filters.getOrDefault("group","");
            boolean reverse="reverse".equals(m.filters.get("sort"));
            for(int i=0,n=0;i<active.size()&&n<m.count;i++){
                int index=reverse?active.size()-1-i:i;
                if(group.isEmpty()||group.equals(active.get(index).group)){
                    selected.set(index);
                    n++;
                }
            }
        }
        return new Config(c.primary_color,c.columns,c.hero_text,c.subtitle,c.button,c.destination,c.icp,c.icpUrl,c.police,c.policeUrl,
            c.modules,selected.stream().mapToObj(active::get).toList());
    }
    Config published(){return projection(latest());}
    public Object front(){return display(latest());}
    private Object display(Config config){
        var result=JSON.convertValue(projection(config),new com.fasterxml.jackson.core.type.TypeReference<Map<String,Object>>(){});
        result.put("initial",config.equals(DEFAULT));
        return result;
    }
    public Object preview(long source){
        require(can("site:preview"));
        return display(at(source));
    }
    @Transactional(readOnly=true)
    public Object state(){
        require(can("site:view"));
        var out=new LinkedHashMap<String,Object>();
        out.put("version",revision(db,"site",false));
        out.put("defaults",DEFAULT);
        out.put("current",latest());
        out.put("history",db.queryForList("""
            SELECT s.id,s.created,s.restored_from,u.realname operator_name FROM community_site s
            LEFT JOIN sys_user u ON u.id=s.operator_id ORDER BY s.id DESC
            """));
        if(can("site:edit")||can("site:preview")||can("site:publish")){
            var rows=db.queryForList("SELECT config FROM community_site_draft WHERE id=1",String.class);
            if(!rows.isEmpty())out.put("draft",parse(rows.get(0)));
        }
        return out;
    }
    public Config history(long source){
        require(source>=0 && (can("site:restore")||can("site:preview")));
        return at(source);
    }
    @Transactional
    public void apply(String action,Change change){
        String op=choice(action,"edit","publish","restore");
        require(can("site:"+op));
        check(revision(db,"site",true)==change.version,"站点已被其他人修改，本地内容已保留，请重新核对版本");
        boolean draft=op.equals("edit"),restore=op.equals("restore");
        if(restore)check(change.source!=null&&change.source>=0,"请选择版本");
        var c=draft?change.config:at(restore?change.source:-1);
        checkConfig(c);
        var previous=latest();
        if(draft){
            if(!db.queryForList("SELECT id FROM community_site_draft WHERE id=1").isEmpty())previous=at(-1);
            db.update("""
                INSERT INTO community_site_draft(id,config,operator_id) VALUES(1,?,?)
                ON DUPLICATE KEY UPDATE config=VALUES(config),operator_id=VALUES(operator_id)
                """,json(c),actor().getId());
        }else{
            db.update("INSERT INTO community_site(config,operator_id,restored_from) VALUES(?,?,?)",json(c),actor().getId(),restore?change.source:null);
            if(!restore)db.update("DELETE FROM community_site_draft WHERE id=1");
        }
        record(db,"site",op,previous,c);
    }
    public String upload(String image){
        require(can("site:edit"));
        check(image!=null&&image.length()<4100000&&image.startsWith("data:image/")&&image.contains(";base64,"),"请上传 3 MB 以内的 PNG 或 JPEG");
        byte[] bytes=Base64.getDecoder().decode(image.substring(image.indexOf(',')+1));
        check(bytes.length<=3000000,"图片超过 3 MB");
        try(var in=ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))){
            var readers=ImageIO.getImageReaders(in);
            check(readers.hasNext(),"图片不可读");
            var reader=readers.next();
            try{
                check(Set.of("jpeg","png").contains(reader.getFormatName().toLowerCase(Locale.ROOT)),"请选择 PNG 或 JPEG");
                reader.setInput(in);
                int w=reader.getWidth(0),h=reader.getHeight(0);
                check(w>0&&h>0&&w<=6000&&h<=6000&&(long)w*h<=12000000,"图片尺寸超限");
                int width=Math.min(w,2200),height=Math.max(1,h*width/w);
                var img=new BufferedImage(width,height,BufferedImage.TYPE_INT_RGB);
                var g=img.createGraphics();
                try{g.setColor(java.awt.Color.WHITE);g.fillRect(0,0,width,height);g.drawImage(reader.read(0),0,0,width,height,null);}finally{g.dispose();}
                var out=new ByteArrayOutputStream();
                ImageIO.write(img,"jpg",out);
                String id=UUID.randomUUID().toString();
                db.update("INSERT INTO community_site_image(id,payload,owner_id) VALUES(?,?,?)",id,out.toByteArray(),actor().getId());
                return id;
            }finally{reader.dispose();}
        }catch(IOException e){throw new IllegalArgumentException("无法读取横幅");}
    }
    byte[] image(String id,boolean publicRead){
        if(publicRead){
            if(published().banners.stream().noneMatch(b->b.image.equals(id)))return null;
        }else require(can("site:preview")||can("site:edit"));
        var rows=db.queryForList("SELECT payload FROM community_site_image WHERE id=?",byte[].class,id);
        return rows.isEmpty()?null:rows.get(0);
    }
    public void follow(String key){
        choice(key,"columns","primary_color","hero_text");
        db.update("UPDATE community_page_config SET status=0 WHERE scope='用户' AND scope_id=? AND config_key=?",actor().getId(),key);
    }
}
