package org.jeecg.modules.community;

import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequestMapping("/community/public/activities")
public class ActivityQueries {
    private final ActivityCatalog catalog;
    public ActivityQueries(ActivityCatalog catalog) { this.catalog=catalog; }

    @GetMapping
    public ActivityCatalog.Page list(@RequestParam MultiValueMap<String,String> params) {
        Community.check(Set.of("keyword","limit","cursor","ids").containsAll(params.keySet()) &&
            params.values().stream().allMatch(v->v.size()==1),"查询参数无效");
        String limit=params.getFirst("limit");
        Community.check(limit==null || limit.matches("[1-9]|10"),"分页数量无效");
        return catalog.open(params.getFirst("keyword"),limit==null?5:Integer.parseInt(limit),params.getFirst("cursor"),params.getFirst("ids"));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ActivityCatalog.Detail> detail(@PathVariable String id,@RequestParam Map<String,String> params) {
        Community.check(params.isEmpty(),"查询参数无效");
        return ResponseEntity.of(catalog.detail(ActivityCatalog.id(id),false));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<?> invalid() { return ResponseEntity.badRequest().body(Map.of("message","查询参数无效")); }
}
