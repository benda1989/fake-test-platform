package org.jeecg.modules.community;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Read-only front page. Private circles, accounts, participation and feedback never enter this projection. */
@RestController
public class PublicFeed {
    // Share the same public projection and visibility rules for listings and direct links.
    private static final String PUBLIC_POSTS = """
        SELECT p.id,p.title,p.content,p.content_html,p.attachment_ids,p.create_time,p.category_id,c.name AS category,
        (SELECT count(*) FROM community_post_reply r WHERE r.post_id=p.id AND r.del_flag=0) AS comments
        FROM community_post p JOIN community_category c ON p.category_id=c.id
        WHERE p.circle_id IS NULL AND p.del_flag=0 AND c.status=1 AND c.del_flag=0
        """;
    private final JdbcTemplate db;
    public PublicFeed(JdbcTemplate db) { this.db=db; }

    @org.springframework.beans.factory.annotation.Autowired Lists lists;
    @org.springframework.beans.factory.annotation.Autowired Site site;
    @GetMapping("/community/public/site")
    public Object site(){return site.front();}
    @GetMapping("/community/public/banner/{id}")
    public ResponseEntity<byte[]> banner(@PathVariable String id){
        var bytes=site.image(id,true);
        if(bytes==null)return ResponseEntity.notFound().build();
        return ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore())
          .contentType(org.springframework.http.MediaType.IMAGE_JPEG).body(bytes);
    }
    @GetMapping("/community/public/list/{kind}")
    public Object page(@PathVariable String kind,@RequestParam Map<String,String> options){
        return lists.page(kind,options,Lists.Scope.GUEST);
    }

    @GetMapping("/community/public")
    public Map<String,Object> feed(@RequestParam(defaultValue="false") boolean legacy) {
        if(!legacy || System.getenv("COMMUNITY_TEST_MAIL")==null)
            return Map.of("categories",lists.page("categories",Map.of(),Lists.Scope.GUEST).get("items"),
                "posts",lists.page("posts",Map.of("size","5"),Lists.Scope.GUEST).get("items"),
                "activities",lists.page("activities",Map.of("size","3","status","active"),Lists.Scope.GUEST).get("items"),
                "circles",lists.page("circles",Map.of(),Lists.Scope.GUEST).get("items"));
        return Map.of(
            "categories",db.queryForList("SELECT id,name,description,status FROM community_category WHERE status=1 AND del_flag=0 ORDER BY sort_no,id"),
            "circles",db.queryForList("""
                SELECT c.id,c.name,c.description,c.scene,c.product_tag,c.status,
                (SELECT count(*) FROM community_circle_member m WHERE m.circle_id=c.id AND m.status=1) AS members
                FROM community_circle c WHERE c.status=1 AND c.del_flag=0 ORDER BY c.id
                """),
            "activities",db.queryForList("""
                SELECT id,title,test_content,requirement,arrangement,%s status,content_html,requirement_html,arrangement_html,attachment_ids
                FROM community_test_activity a %s
                WHERE %s AND del_flag=0 ORDER BY id DESC
                """.formatted(ActivityPlan.status("a"),ActivityPlan.join("a"),ActivityPlan.visible("a"))),
            "posts",db.queryForList(PUBLIC_POSTS + " ORDER BY p.id DESC LIMIT 100")
        );
    }

    @GetMapping("/community/public/posts/{id}")
    public ResponseEntity<?> post(@PathVariable String id, @RequestParam Map<String,String> params) {
        if (!params.isEmpty()) return ResponseEntity.badRequest().body(Map.of("message","查询参数无效"));
        long postId;
        try {
            postId = ActivityCatalog.id(id);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message","编号无效"));
        }
        return ResponseEntity.of(db.queryForList(PUBLIC_POSTS + " AND p.id=?", postId).stream().findFirst());
    }
}
