package org.jeecg.modules.system.service;

/** Optional identity mapping for the community deployment. */
public interface CommunityLogin {
    record Identity(String username,int generation) {}
    Identity resolve(String login);
    boolean register(String userId,Identity identity,String token);
}
