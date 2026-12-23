package org.jeecg.modules.community;

import java.net.URI;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.jeecg.modules.community.Community.*;

/** One clock for the public directory, signup, test entry and feedback. Windows are [start,end). */
public record ActivityPlan(boolean enabled, Long recruitStart, Long recruitEnd, Long testStart, Long testEnd,
                           Long feedbackStart, Long feedbackEnd, String loginUrl) {
    static final String TIMES = ",pl.recruit_start,pl.recruit_end,pl.test_start,pl.test_end,pl.feedback_start,pl.feedback_end";
    static final String NOW = "CAST(UNIX_TIMESTAMP(CURRENT_TIMESTAMP(3))*1000 AS UNSIGNED)";
    static final String RECRUITING = "(pl.activity_id IS NULL OR ("+NOW+">=pl.recruit_start AND "+NOW+"<pl.recruit_end))";
    static final String FEEDBACK = "(pl.activity_id IS NULL OR ("+NOW+">=pl.feedback_start AND "+NOW+"<pl.feedback_end AND "+NOW+"<pl.test_end))";
    static String visible(String alias) {
        return status(alias)+" IN ('发布','待测试','进行中')";
    }
    static String join(String alias) {
        return " LEFT JOIN community_activity_plan pl ON pl.activity_id="+alias+".id ";
    }
    // The saved mode is never overwritten by a timer. Filtering and paging use the same effective status as the cards.
    static String status(String alias) {
        String raw=alias+".status";
        return "(CASE WHEN "+raw+"<>'自动' THEN "+raw+
            " WHEN pl.activity_id IS NULL OR "+NOW+"<pl.recruit_start THEN '草稿'"+
            " WHEN "+NOW+"<pl.recruit_end THEN '发布' WHEN "+NOW+"<pl.test_start THEN '待测试'"+
            " WHEN "+NOW+"<pl.test_end THEN '进行中' ELSE '结束' END)";
    }
    void save(JdbcTemplate db, long id) {
        if(!enabled){
            db.update("DELETE FROM community_activity_plan WHERE activity_id=?",id);
            return;
        }
        check(recruitStart!=null && recruitEnd!=null && testStart!=null && testEnd!=null &&
              feedbackStart!=null && feedbackEnd!=null,"请填写三个环节的开始和结束时间");
        check(recruitStart>0 && recruitStart<recruitEnd && testStart<testEnd && feedbackStart<feedbackEnd &&
              Math.max(feedbackEnd,testEnd)<253402300800000L,"各环节结束时间应晚于开始时间");
        check(testStart>=recruitEnd,"测试开始时间不能早于招募结束时间");
        check(feedbackStart>=testStart,"问题与建议的开放时间不能早于测试开始时间");
        check(feedbackEnd<=testEnd,"问题与建议的结束时间不能晚于测试结束时间");
        String url=text(loginUrl,1000);
        URI uri;
        try { uri=URI.create(url); }
        catch(IllegalArgumentException invalid){ throw new IllegalArgumentException("请检查测试网站登录地址"); }
        check("https".equals(uri.getScheme()) && uri.getHost()!=null && uri.getUserInfo()==null,
              "测试网站需使用有效的 HTTPS 登录地址");
        db.update("""
            INSERT INTO community_activity_plan(activity_id,recruit_start,recruit_end,test_start,test_end,feedback_start,feedback_end,login_url)
            VALUES(?,?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE
            recruit_start=VALUES(recruit_start),recruit_end=VALUES(recruit_end),test_start=VALUES(test_start),
            test_end=VALUES(test_end),feedback_start=VALUES(feedback_start),feedback_end=VALUES(feedback_end),login_url=VALUES(login_url)
            """,id,recruitStart,recruitEnd,testStart,testEnd,feedbackStart,feedbackEnd,url);
    }
}
