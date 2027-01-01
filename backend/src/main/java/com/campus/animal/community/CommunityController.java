package com.campus.animal.community;

import com.campus.animal.support.api.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/community/posts")
public class CommunityController {
    private final CommunityPosts posts;
    public CommunityController(CommunityPosts posts){this.posts=posts;}
    @GetMapping("/capabilities")
    public CommunityPosts.Capabilities capabilities(){return posts.capabilities();}
    @GetMapping
    public CommunityPosts.Page<CommunityPosts.Post> list(@AuthenticationPrincipal CurrentUser actor,
            @RequestParam(defaultValue="PUBLIC") String view,@RequestParam(defaultValue="") String topic,
            @RequestParam(required=false) String referenceType,@RequestParam(required=false) Long referenceId,
            @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="12") int size,
            @RequestParam(defaultValue="createdAt,desc") String sort,@RequestParam(defaultValue="false") boolean followedAnimals){return posts.list(actor,view,topic,referenceType,referenceId,page,size,sort,followedAnimals);}
    @GetMapping("/{id}") public CommunityPosts.Post get(@PathVariable long id){return posts.get(id);}
    @GetMapping("/{id}/history") public CommunityPosts.Page<CommunityPosts.History> history(@AuthenticationPrincipal CurrentUser actor,@PathVariable long id,
            @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="10") int size){return posts.history(actor,id,page,size);}
    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    public CommunityPosts.Ref create(@AuthenticationPrincipal CurrentUser actor,@RequestBody CommunityPosts.Create command,
            @RequestHeader(value="Idempotency-Key",required=false) String key,HttpServletRequest req){return posts.create(actor,command,key,trace(req));}
    @PutMapping("/{id}") public CommunityPosts.Result edit(@AuthenticationPrincipal CurrentUser actor,@PathVariable long id,
            @RequestBody CommunityPosts.Edit command,HttpServletRequest req){return posts.edit(actor,id,command,trace(req));}
    @DeleteMapping("/{id}") public CommunityPosts.Result delete(@AuthenticationPrincipal CurrentUser actor,@PathVariable long id,
            @RequestParam Integer version,HttpServletRequest req){return posts.delete(actor,id,version,trace(req));}
    private static String trace(HttpServletRequest req){return (String)req.getAttribute("requestId");}
}
