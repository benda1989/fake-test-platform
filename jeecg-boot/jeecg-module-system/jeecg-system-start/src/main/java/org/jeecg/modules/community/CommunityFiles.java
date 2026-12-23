package org.jeecg.modules.community;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import static org.jeecg.modules.community.Community.*;

@Service
public class CommunityFiles {
    private static final int MB=1024*1024;
    private static final Map<String,String> MIME=Map.ofEntries(
        Map.entry("png","image/png"), Map.entry("jpg","image/jpeg"), Map.entry("jpeg","image/jpeg"),
        Map.entry("webp","image/webp"), Map.entry("pdf","application/pdf"), Map.entry("txt","text/plain"),
        Map.entry("csv","text/csv"), Map.entry("mp4","video/mp4"),
        Map.entry("docx","application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
        Map.entry("xlsx","application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
        Map.entry("pptx","application/vnd.openxmlformats-officedocument.presentationml.presentation")
    );

    public record Info(String id, String name, String type, int size) {}
    private final JdbcTemplate db;
    public CommunityFiles(JdbcTemplate db) { this.db=db; }

    // Use an extension allowlist plus a format signature, never the browser-supplied MIME type.
    private static boolean matches(String extension,byte[] bytes) {
        String prefix=new String(bytes,0,Math.min(16,bytes.length),StandardCharsets.ISO_8859_1);
        return switch(extension) {
            case "jpg","jpeg" -> prefix.startsWith("\u00ff\u00d8\u00ff");
            case "png" -> prefix.startsWith("\u0089PNG\r\n\032\n");
            case "webp" -> prefix.startsWith("RIFF") && prefix.startsWith("WEBP",8);
            case "pdf" -> prefix.startsWith("%PDF-");
            case "mp4" -> prefix.startsWith("ftyp",4);
            case "docx","xlsx","pptx" -> prefix.startsWith("PK\003\004");
            case "txt","csv" -> {
                boolean text=true;
                for(byte b:bytes) if(b==0) { text=false; break; }
                yield text;
            }
            default -> false;
        };
    }

    @Transactional
    public Info upload(MultipartFile file) throws IOException {
        require(can("portal:view") && List.of("post:add","post:edit","post:moderate","reply:add",
            "activity:publish","issue:add","feedback:reply","feedback:append","feedback:correct").stream().anyMatch(Community::can));
        String name=text(file.getOriginalFilename(),150);
        check(!name.matches(".*[\\p{Cntrl}/\\\\\"].*") && name.indexOf('.')>0,"请使用有效的文件名");
        String ext=name.substring(name.lastIndexOf('.')+1).toLowerCase(Locale.ROOT);
        String mime=MIME.get(ext);
        check(mime!=null,"不支持该文件格式");
        int max=mime.startsWith("image/")?5:20;
        check(!file.isEmpty() && file.getSize()<=max*MB,"文件不能为空且不能超过 "+max+" MB");
        byte[] bytes=file.getBytes();
        check(matches(ext,bytes),"文件内容与格式不匹配");
        db.update("DELETE FROM community_file WHERE kind IS NULL AND created_at<NOW()-INTERVAL 24 HOUR LIMIT 100");
        long pending=db.queryForObject("SELECT COALESCE(SUM(size_bytes),0) FROM community_file WHERE uploader=? AND kind IS NULL",Long.class,me());
        check(pending+bytes.length<=250L*MB,"临时文件超过 250 MB，请先提交已有内容或稍后再试");
        String id=UUID.randomUUID().toString();
        db.update("INSERT INTO community_file(id,uploader,filename,mime,size_bytes,payload) VALUES(?,?,?,?,?,?)",
            id,me(),name,mime,bytes.length,bytes);
        return new Info(id,name,mime,bytes.length);
    }

    /** Files are staged for their uploader, then belong exclusively to a single business record. */
    @Transactional(propagation=Propagation.MANDATORY)
    public void bind(String kind,long object,Set<String> imageIds,List<String> attachmentIds) {
        var ids=new TreeSet<>(imageIds);
        if(attachmentIds!=null) for(String id:attachmentIds)
            check(id!=null && ids.add(id),"请勿重复添加文件");
        check(ids.size()<=10,"每条内容最多包含 10 张图片和附件（合计）");
        for(String id:ids) {
            check(id.matches("[0-9a-f-]{36}"),"无效的附件编号");
            var matches=db.queryForList("""
                SELECT mime FROM community_file WHERE id=? AND
                ((kind IS NULL AND uploader=? AND created_at>=NOW()-INTERVAL 24 HOUR) OR (kind=? AND object_id=?))
                FOR UPDATE
                """,String.class,id,me(),kind,object);
            check(matches.size()==1,"附件已过期或不可用，请重新上传");
            check(!imageIds.contains(id) || matches.get(0).startsWith("image/"),"正文只能插入图片");
            db.update("UPDATE community_file SET kind=?,object_id=? WHERE id=? AND kind IS NULL",kind,object,id);
        }
        var previous=db.queryForList("SELECT id FROM community_file WHERE kind=? AND object_id=? FOR UPDATE",String.class,kind,object);
        for(String id:previous) if(!ids.contains(id)) db.update("DELETE FROM community_file WHERE id=?",id);
    }

    @Transactional(propagation=Propagation.MANDATORY)
    public void remove(String kind,long object) {
        db.update("DELETE FROM community_file WHERE kind=? AND object_id=?",kind,object);
        if("post".equals(kind)) db.update("""
            DELETE FROM community_file WHERE kind='reply' AND object_id IN
            (SELECT id FROM community_post_reply WHERE post_id=?)
            """,object);
    }
}
