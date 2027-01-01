package com.campus.animal.community.api;

import com.campus.animal.support.api.CurrentUser;

/** C implements this; D calls it for each COMMUNITY_POST media read, including anonymous reads. */
public interface CommunityMediaAccessPort {
    boolean canRead(CurrentUser actorOrGuest, long postId, long mediaId);
}
