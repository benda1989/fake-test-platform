package org.jeecg.modules.community;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.apache.shiro.authz.annotation.RequiresPermissions;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import static org.jeecg.modules.community.Community.*;

@RestController
@RequestMapping("/community")
public class CommunityFileController {
    private final Community service;
    private final CommunityFiles files;
    private final JdbcTemplate db;

    public CommunityFileController(Community service,CommunityFiles files) {
        this.service=service;
        this.files=files;
        this.db=service.jdbc();
    }

    @PostMapping(value="/files",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequiresPermissions("community:portal:view")
    public CommunityFiles.Info upload(@RequestParam("file") MultipartFile file) throws IOException {
        Accounts.speaking(db);
        return files.upload(file);
    }

    @GetMapping({"/files/{id}","/files/{id}/{action:meta}"})
    @RequiresPermissions("community:portal:view")
    @Transactional(readOnly=true)
    public ResponseEntity<?> read(@PathVariable String id,@PathVariable(required=false) String action) {
        return serve(id,action!=null,true);
    }

    @GetMapping({"/public/files/{id}","/public/files/{id}/{action:meta}"})
    @Transactional(readOnly=true)
    public ResponseEntity<?> guest(@PathVariable String id,@PathVariable(required=false) String action) {
        return serve(id,action!=null,false);
    }

    private ResponseEntity<?> serve(String id,boolean meta,boolean authenticated) {
        if(!id.matches("[0-9a-f-]{36}")) return ResponseEntity.notFound().build();
        var rows=db.queryForList("""
            SELECT filename,mime,size_bytes,kind,object_id,uploader FROM community_file
            WHERE id=? AND (kind IS NOT NULL OR created_at>=NOW()-INTERVAL 24 HOUR)
            """,id);
        if(rows.isEmpty() || !visible(rows.get(0),authenticated)) return ResponseEntity.notFound().build();
        var row=rows.get(0);
        var info=new CommunityFiles.Info(id,(String)row.get("filename"),(String)row.get("mime"),
            ((Number)row.get("size_bytes")).intValue());
        var response=ResponseEntity.ok().cacheControl(CacheControl.noStore());
        if(meta) return response.body(info);
        var disposition=info.type().startsWith("image/")?ContentDisposition.inline():ContentDisposition.attachment();
        return response.contentType(MediaType.parseMediaType(info.type()))
            .header("X-Content-Type-Options","nosniff")
            .header("Content-Disposition",disposition.filename(info.name(),StandardCharsets.UTF_8).build().toString())
            .body(db.queryForObject("SELECT payload FROM community_file WHERE id=?",byte[].class,id));
    }

    private boolean exists(String query,Object... args) {
        return !db.queryForList(query,args).isEmpty();
    }

    // Re-evaluate visibility on every request, including metadata. A UUID alone grants no access.
    private boolean visible(Map<String,Object> file,boolean authenticated) {
        String kind=(String)file.get("kind");
        if(kind==null) return authenticated && me().equals(file.get("uploader"));
        long id=((Number)file.get("object_id")).longValue();
        if("activity".equals(kind)) return exists("""
            SELECT id FROM community_test_activity a %s WHERE a.id=? AND a.del_flag=0
            AND (%s OR ?)
            """.formatted(ActivityPlan.join("a"),ActivityPlan.visible("a")),id,authenticated && can("activities:view"));
        if(!authenticated) return "post".equals(kind) && exists("""
            SELECT p.id FROM community_post p JOIN community_category c ON c.id=p.category_id
            WHERE p.id=? AND p.del_flag=0 AND p.circle_id IS NULL AND c.status=1 AND c.del_flag=0
            """,id);
        switch(kind) {
            case "post" -> service.visible(id);
            case "reply" -> {
                var posts=db.queryForList("SELECT post_id FROM community_post_reply WHERE id=? AND del_flag=0",Long.class,id);
                if(posts.isEmpty()) return false;
                service.visible(posts.get(0));
            }
            case "issue" -> {
                return exists("SELECT id FROM community_issue i WHERE id=? AND del_flag=0 AND (create_by=? OR "+FeedbackAccess.predicate("i","issues:view")+")",
                    id,me(),actor().getId());
            }
            case "feedback" -> {
                return exists("""
                    SELECT h.id FROM community_feedback_handle h JOIN community_issue i ON h.issue_id=i.id
                    WHERE h.id=? AND h.del_flag=0 AND i.del_flag=0 AND (i.create_by=? OR %s)
                    """.formatted(FeedbackAccess.predicate("i","issues:view")),id,me(),actor().getId());
            }
            default -> { return false; }
        }
        return true;
    }

    @ExceptionHandler(Denied.class)
    public ResponseEntity<?> inaccessible() { return ResponseEntity.notFound().build(); }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<?> invalid(IllegalArgumentException ex) {
        return ResponseEntity.badRequest().body(Map.of("message",ex.getMessage()));
    }
}
