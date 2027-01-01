package com.campus.animal.community.api;

import com.campus.animal.support.api.CurrentUser;
import java.util.List;

/** D adapter: must join the caller's core DB transaction; no REQUIRES_NEW or independent commit. */
public interface CommunityMediaPort {
    /** True only when exact replacement AND live object read authorization are wired. */
    boolean available();
    /** Exact replacement of COMMUNITY_POST bindings, including empty-list detach. Validate READY,
     * author/ownership, COMMUNITY_POST purpose, safety, unique IDs and <=9 first. */
    void replaceBindings(CurrentUser actor, long postId, List<Long> mediaIds);
}
