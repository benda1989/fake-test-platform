package org.jeecg.modules.community;

import java.io.*;
import java.awt.image.BufferedImage;
import java.awt.RenderingHints;
import java.util.*;
import javax.imageio.ImageIO;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import static org.jeecg.modules.community.Community.*;

@RestController
public class Pictures {
    private final JdbcTemplate db;
    Pictures(JdbcTemplate db){this.db=db;}

    // Bind only the downsampled square in the same transaction as the record.
    static void save(JdbcTemplate db,String kind,Object target,String image){
        if(image==null)return;
        if(image.isEmpty()){
            db.update("DELETE FROM community_picture WHERE kind=? AND target=?",kind,target.toString());
            return;
        }
        check(image.length()<2800000 && (image.startsWith("data:image/png;base64,") || image.startsWith("data:image/jpeg;base64,")),"请选择 2 MB 以内的 PNG 或 JPEG");
        try {
            byte[] bytes=Base64.getDecoder().decode(image.substring(image.indexOf(',')+1));
            check(bytes.length<=2097152,"图片超过 2 MB");
            try(var stream=ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))){
                var readers=ImageIO.getImageReaders(stream);
                check(readers.hasNext(),"无法识别图片");
                var reader=readers.next();
                try{
                    check(Set.of("png","jpeg").contains(reader.getFormatName().toLowerCase(Locale.ROOT)),"格式错误");
                    reader.setInput(stream);
                    int w=reader.getWidth(0),h=reader.getHeight(0),n=Math.min(w,h);
                    check(n>0 && w<=6000 && h<=6000 && (long)w*h<=16000000,"图片像素超限");
                    var thumb=new BufferedImage(160,160,BufferedImage.TYPE_INT_ARGB);
                    var g=thumb.createGraphics();
                    try{
                        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                        g.drawImage(reader.read(0),0,0,160,160,(w-n)/2,(h-n)/2,(w-n)/2+n,(h-n)/2+n,null);
                    }finally{g.dispose();}
                    var out=new ByteArrayOutputStream();
                    ImageIO.write(thumb,"png",out);
                    db.update("""
                        INSERT INTO community_picture(kind,target,version,thumbnail) VALUES(?,?,?,?)
                        ON DUPLICATE KEY UPDATE version=VALUES(version),thumbnail=VALUES(thumbnail)
                        """,kind,target.toString(),UUID.randomUUID().toString(),out.toByteArray());
                }finally{reader.dispose();}
            }
        }catch(IOException|IllegalArgumentException e){throw new IllegalArgumentException("请上传有效的 PNG 或 JPEG，最大 2 MB、1600 万像素");}
    }

    @GetMapping({"/community/public/image/{version}","/community/image/{version}"})
    public ResponseEntity<byte[]> image(@PathVariable String version,jakarta.servlet.http.HttpServletRequest req){
        boolean signed=!req.getServletPath().contains("/public/");
        var image=db.query("""
            SELECT thumbnail FROM community_picture p WHERE p.version=? AND (
            (kind='avatar' AND ?)
            OR (kind='products' AND ?)
            OR (kind='categories' AND EXISTS(SELECT 1 FROM community_category WHERE id=p.target AND del_flag=0 AND (status=1 OR ?)))
            OR (kind='circles' AND EXISTS(SELECT 1 FROM community_circle WHERE id=p.target AND del_flag=0 AND (status=1 OR ?)))
            OR (kind='activities' AND EXISTS(SELECT 1 FROM community_test_activity a %s WHERE a.id=p.target AND a.del_flag=0 AND (%s OR ?))))
            """.formatted(ActivityPlan.join("a"),ActivityPlan.visible("a")),(r,n)->r.getBytes(1),version,signed,signed&&can("products:view"),signed&&can("categories:view"),signed&&can("circles:view"),signed&&can("activities:view"));
        if(image.isEmpty())return ResponseEntity.notFound().build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_PNG).body(image.get(0));
    }
}
