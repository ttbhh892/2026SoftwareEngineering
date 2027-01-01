package com.campus.animal.community.api;

import com.campus.animal.support.api.CurrentUser;
import java.util.List;

/** Optional #55 pre-publication hook. No provider means no automated moderation is claimed.
 * Throw a BusinessException (e.g. 422) to refuse publication; governance workflows remain #55. */
public interface CommunityContentPolicy {
    void requirePublishable(CurrentUser actor, String content, List<Long> mediaIds);
}
