package org.jeecg.modules.community;

import java.util.*;
import org.springframework.stereotype.Service;
import static org.jeecg.modules.community.Community.*;
import org.jeecg.modules.community.CommunityDirectory.Entry;

/** The caller never supplies the account. Only projected fields reach the model. */
@Service
class PersonalQueries {
    record Selection(List<String> ids,long total) {}
    record Page(List<Entry> items,boolean more) {}
    private final MyRecords mine;
    private final Lists lists;
    private final Community service;
    private final CommunityDirectory directory;

    PersonalQueries(MyRecords mine,Lists lists,Community service,CommunityDirectory directory) {
        this.mine=mine;
        this.lists=lists;
        this.service=service;
        this.directory=directory;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String,Object>> rows(Map<?,?> page) {
        return (List<Map<String,Object>>)page.get("items");
    }

    Selection select(String name,String keyword) {
        boolean activities=name.equals("list_available_activities");
        String filter=switch(name) {
            case "list_my_circles","list_joinable_circles" -> "joined";
            case "list_available_activities" -> "available";
            default -> throw new Denied();
        };
        var page=lists.page(activities?"activities":"circles",
            Map.of(filter,name.equals("list_joinable_circles")?"false":"true","size","10","keyword",keyword),Lists.Scope.FRONT);
        return new Selection(rows(page).stream().map(r->r.get("id").toString()).toList(),((Number)page.get("total")).longValue());
    }

    private static String field(Map<String,Object> row,String key) {
        return Objects.toString(row.get(key),"");
    }

    Page query(String name,String keyword) {
        if(name.equals("list_my_issues") || name.equals("list_my_signups")) {
            var topic=name.equals("list_my_signups")?CommunityDirectory.Topic.SIGNUPS:CommunityDirectory.Topic.ISSUES;
            var page=directory.page(topic,keyword.isEmpty()?null:keyword,10,null,null);
            return new Page(page.items(),page.nextCursor()!=null);
        }
        if(name.equals("list_products")) {
            var entries=service.products().stream().filter(r->"1".equals(field(r,"status")) || Boolean.TRUE.equals(r.get("status")))
                .filter(r->(field(r,"name")+" "+field(r,"code")).toLowerCase(Locale.ROOT).contains(keyword.toLowerCase(Locale.ROOT)))
                .limit(11).map(r->new Entry(field(r,"code"),field(r,"name"),field(r,"code"),"产品编码")).toList();
            return new Page(entries.stream().limit(10).toList(),entries.size()>10);
        }
        String tab=switch(name) {
            case "list_my_posts" -> "";
            case "list_received_replies" -> "received";
            case "list_sent_replies" -> "sent";
            case "list_received_likes" -> "likes";
            case "list_given_likes" -> "given";
            default -> throw new Denied();
        };
        var page=(Map<?,?>)(tab.isEmpty()?mine.page("posts",Map.of("size","10","keyword",keyword)):
            mine.page("interactions",Map.of("size","10","tab",tab)));
        var entries=rows(page).stream().map(r->new Entry(field(r,"id"),field(r,"title"),
            tab.isEmpty()?field(r,"content"):field(r,"excerpt"),
            tab.isEmpty()?field(r,"category"):field(r,"person")+" · "+field(r,"happened"))).toList();
        return new Page(entries,((Number)page.get("total")).longValue()>entries.size());
    }
}
