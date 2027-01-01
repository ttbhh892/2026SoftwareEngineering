package com.campus.animal.community.api;

import com.campus.animal.support.api.CurrentUser;

/** External domains validate their own resource references. No direct cross-domain table reads. */
public interface CommunityReferencePort {
    boolean supports(String type);
    boolean canReference(CurrentUser actor, String type, long id);
}
