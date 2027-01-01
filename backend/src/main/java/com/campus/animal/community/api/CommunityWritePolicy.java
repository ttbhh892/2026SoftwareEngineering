package com.campus.animal.community.api;

import com.campus.animal.support.api.CurrentUser;

/** Optional extension for #56. Before that task, only account status and publishing quota apply. */
public interface CommunityWritePolicy {
    void requirePublishingAllowed(CurrentUser actor);
}
