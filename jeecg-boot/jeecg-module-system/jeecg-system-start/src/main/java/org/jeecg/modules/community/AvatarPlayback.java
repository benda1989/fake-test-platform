package org.jeecg.modules.community;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import static org.jeecg.modules.community.Community.*;

/** Only the latest, server-authored answer crosses the private SSH connection. */
@Service
class AvatarPlayback {
    private final ConversationMemory memory;
    private final AssistantActions actions;
    private final Accounts accounts;
    private final Semaphore slot=new Semaphore(1);
    private final String host;
    private final boolean enabled;

    AvatarPlayback(ConversationMemory memory,AssistantActions actions,Accounts accounts,
                   @Value("${COMMUNITY_AVATAR_HOST:}") String host,
                   @Value("${community.assistant.enabled:true}") boolean enabled) {
        this.memory=memory;
        this.actions=actions;
        this.accounts=accounts;
        this.host=host;
        this.enabled=enabled;
    }

    boolean configured() {
        return enabled && host.matches("[a-zA-Z0-9_][a-zA-Z0-9_.@-]{0,127}");
    }

    private String current(Assistant.Context ctx,String id) {
        actions.authorize("ai:chat");
        require(accounts.allowed(actor().getId(),ctx.login()));
        return memory.playback(ctx,id);
    }

    void stream(Assistant.Context ctx,String id,HttpServletResponse response) throws IOException {
        require(enabled && id.length()==36);
        String answer=current(ctx,id);
        response.setHeader("Cache-Control","private, no-store");
        response.setHeader("X-Accel-Buffering","no");
        if(!configured() || answer.length()>1200) {
            response.setStatus(503);
            return;
        }
        if(!slot.tryAcquire()) {
            response.setStatus(429);
            return;
        }
        try {
            // No shell interpolation of text, tokens, credentials, or request-supplied paths.
            var builder=new ProcessBuilder("ssh","-T","-oBatchMode=yes","-oStrictHostKeyChecking=yes",
                "-oConnectTimeout=5","-oServerAliveInterval=8","-oServerAliveCountMax=2",host,
                "exec curl --silent --fail --no-buffer --max-time 180 --unix-socket \"$HOME/community-avatar/avatar.sock\" "+
                "-H 'Content-Type: text/plain' --data-binary @- http://localhost/speak");
            builder.environment().keySet().retainAll(java.util.Set.of("PATH","HOME","SSH_AUTH_SOCK","LANG"));
            builder.redirectError(ProcessBuilder.Redirect.DISCARD);
            Process process=builder.start();
            try {
                try(var stdin=process.getOutputStream()) {
                    stdin.write(answer.getBytes(StandardCharsets.UTF_8));
                }
                try(var input=process.getInputStream()) {
                    byte[] buffer=new byte[16384];
                    long checkAt=0;
                    var output=response.getOutputStream();
                    for(int n;(n=input.read(buffer))!=-1;) {
                        if(System.currentTimeMillis()>=checkAt) {
                            try {
                                current(ctx,id);
                            } catch (Denied | ConversationMemory.Replaced | ConversationMemory.Expired e) {
                                if(response.isCommitted()) return;
                                throw e;
                            }
                            checkAt=System.currentTimeMillis()+2000;
                        }
                        if(!response.isCommitted()) response.setContentType("video/mp4");
                        output.write(buffer,0,n);
                        output.flush();
                    }
                    if(!process.waitFor(3,TimeUnit.SECONDS) || process.exitValue()!=0 || !response.isCommitted())
                        throw new IOException("Avatar unavailable");
                }
            } finally {
                if(process.isAlive()) process.destroyForcibly();
            }
        } catch(IOException | InterruptedException e) {
            if(e instanceof InterruptedException) Thread.currentThread().interrupt();
            if(!response.isCommitted()) response.setStatus(503);
        } finally {
            slot.release();
        }
    }
}
