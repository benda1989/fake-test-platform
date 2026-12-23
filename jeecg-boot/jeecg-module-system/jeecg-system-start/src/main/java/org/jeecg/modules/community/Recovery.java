package org.jeecg.modules.community;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import java.nio.file.*;
import java.util.*;
import static org.jeecg.modules.community.Community.*;
import static org.jeecg.modules.community.AssistantActions.digest;

@Service
class Recovery {
    final Accounts accounts;
    final org.springframework.jdbc.core.JdbcTemplate db;
    final ObjectProvider<JavaMailSender> sender;
    final String test=System.getenv("COMMUNITY_TEST_MAIL"),from=System.getenv("COMMUNITY_MAIL_FROM"),site=System.getenv("COMMUNITY_SITE");
    Recovery(Accounts accounts,ObjectProvider<JavaMailSender> sender,org.springframework.jdbc.core.JdbcTemplate db){this.db=db;this.accounts=accounts;this.sender=sender;}
    boolean ready(){return test!=null || (sender.getIfAvailable()!=null && from!=null && site!=null && site.startsWith("https://"));}
    void deliver(String email,String content){
        try {
            if(test!=null){
                Files.writeString(Path.of(test,UUID.randomUUID()+".eml"),email+"\n"+content,StandardOpenOption.CREATE_NEW);
                return;
            }
            var message=new SimpleMailMessage();
            message.setFrom(from);
            message.setTo(email);
            message.setSubject("产品共创社区 · 账号安全");
            message.setText(content);
            sender.getObject().send(message);
        }catch(Exception ex){throw new IllegalArgumentException("邮件暂时无法发送，请联系平台支持");}
    }
    public record Mail(String account,String password,String token,String next,String confirm,Boolean admin){}
    @Transactional
    public void send(Mail m,boolean bind){
        check(ready(),"未配置邮件服务，请联系平台支持核验身份");
        String key=text(m.account,254);
        String id,email;
        if(bind){
            accounts.verify(m.password);
            id=actor().getId();
            check(key.matches("[^@\\s,;<>]+@[^@\\s,;<>]+[.][a-zA-Z]{2,}"),"邮箱格式无效");
            email=key;
        }else{
            var result=db.queryForList("SELECT user_id,email FROM community_account WHERE (login_name=? OR email=?) AND email IS NOT NULL AND blocked=0 FOR UPDATE",key,key);
            if(result.size()!=1)return;
            id=result.get(0).get("user_id").toString();
            email=result.get(0).get("email").toString();
        }
        String purpose=bind?"bind":"reset";
        if(!db.queryForList("SELECT 1 FROM community_mail WHERE user_id=? AND purpose=? AND sent>NOW()-INTERVAL 60 SECOND",id,purpose).isEmpty())return;
        String token=UUID.randomUUID().toString()+UUID.randomUUID();
        db.update("""
          INSERT INTO community_mail(user_id,purpose,email,digest) VALUES(?,?,?,?)
          ON DUPLICATE KEY UPDATE email=VALUES(email),digest=VALUES(digest),sent=NOW()
          """,id,purpose,email,digest(token));
        deliver(email,(bind?"验证邮箱":"重置密码")+"，15 分钟内有效。非本人操作请忽略。\n"+
          (test==null?site:"http://127.0.0.1:13106")+(Boolean.TRUE.equals(m.admin)?"/admin":"/")+"#"+purpose+"/"+token);
    }
    @Transactional
    public void finish(Mail m,boolean bind){
        String hash=digest(text(m.token,80));
        var rows=db.queryForList("""
           SELECT a.user_id,b.email FROM community_account a JOIN community_mail b ON b.user_id=a.user_id
           WHERE a.blocked=0 AND b.digest=? AND b.purpose=? AND b.sent>NOW()-INTERVAL 15 MINUTE FOR UPDATE
           """,hash,bind?"bind":"reset");
        check(rows.size()==1,"链接已过期或已使用");
        String id=rows.get(0).get("user_id").toString(),email=rows.get(0).get("email").toString();
        if(bind){
            check(id.equals(actor().getId()),"请登录申请验证的账号");
            db.update("UPDATE community_account SET email=? WHERE user_id=?",email,id);
            db.update("DELETE FROM community_mail WHERE user_id=?",id);
        }else{
            accounts.change(id,m.next,m.confirm);
            deliver(email,"您的社区密码已重置，如非本人操作请联系平台支持。");
        }
    }
}

@RestController
@RequestMapping("/community/public/mail")
class MailController {
    final Recovery recovery;
    MailController(Recovery recovery){this.recovery=recovery;}
    @PostMapping("/request") public void send(@RequestBody Recovery.Mail m){
        try{recovery.send(m,false);}catch(IllegalArgumentException e){if(!recovery.ready())throw e;}
    }
    @PostMapping("/reset") public void reset(@RequestBody Recovery.Mail m){recovery.finish(m,false);}
    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<?> error(IllegalArgumentException e){return ResponseEntity.badRequest().body(Map.of("message",e.getMessage()));}
}
