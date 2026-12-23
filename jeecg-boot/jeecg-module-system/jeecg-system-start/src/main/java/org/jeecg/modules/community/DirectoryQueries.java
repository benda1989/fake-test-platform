package org.jeecg.modules.community;

import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;
import java.util.*;
import static org.jeecg.modules.community.CommunityDirectory.Topic;

@RestController
@RequestMapping("/community/public")
class DirectoryQueries {
    private final CommunityDirectory directory;
    DirectoryQueries(CommunityDirectory directory) { this.directory=directory; }

    @GetMapping("/{section:circles|categories|posts}")
    public CommunityDirectory.Page list(@PathVariable String section,@RequestParam MultiValueMap<String,String> params) {
        Community.check(Set.of("keyword","limit","cursor","ids").containsAll(params.keySet()) &&
            params.values().stream().allMatch(v->v.size()==1),"查询参数无效");
        String limit=params.getFirst("limit");
        Community.check(limit==null || limit.matches("[1-9]|10"),"分页数量无效");
        Topic topic=switch(section) {
            case "circles" -> Topic.CIRCLES;
            case "categories" -> Topic.CATEGORIES;
            case "posts" -> Topic.POSTS;
            default -> throw new IllegalArgumentException();
        };
        Community.check(topic==Topic.CIRCLES || !params.containsKey("ids"),"查询参数无效");
        return directory.page(topic,params.getFirst("keyword"),limit==null?5:Integer.parseInt(limit),params.getFirst("cursor"),params.getFirst("ids"));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<?> invalid() { return ResponseEntity.badRequest().body(Map.of("message","查询参数无效")); }
}
