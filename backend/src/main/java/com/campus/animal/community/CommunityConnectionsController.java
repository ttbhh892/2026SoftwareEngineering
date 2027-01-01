package com.campus.animal.community;

import com.campus.animal.community.api.CommunityReferencePort.ReferencePage;
import com.campus.animal.support.api.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/community")
class CommunityConnectionsController {
    private final CommunityReferences references; private final CommunityFollows follows;
    CommunityConnectionsController(CommunityReferences references, CommunityFollows follows) {this.references=references;this.follows=follows;}
    @GetMapping("/reference-options") ReferencePage choices(@AuthenticationPrincipal CurrentUser actor,@RequestParam String type,
        @RequestParam(defaultValue="") String q,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="12") int size) {
        return references.search(actor,type,q,page,size);
    }
    @GetMapping("/animal-follows") CommunityFollows.Page mine(@AuthenticationPrincipal CurrentUser actor,
        @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="12") int size) {return follows.mine(actor,page,size);}
    @PutMapping("/animal-follows/{animalId}") CommunityFollows.FollowResult follow(@AuthenticationPrincipal CurrentUser actor,@PathVariable long animalId,HttpServletRequest r) {
        return follows.set(actor,animalId,true,(String)r.getAttribute("requestId"));
    }
    @DeleteMapping("/animal-follows/{animalId}") CommunityFollows.FollowResult unfollow(@AuthenticationPrincipal CurrentUser actor,@PathVariable long animalId,HttpServletRequest r) {
        return follows.set(actor,animalId,false,(String)r.getAttribute("requestId"));
    }
}
