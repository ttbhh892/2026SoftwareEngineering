package com.campus.animal.support.api;

import java.util.List;

/** Implemented by #28. All reference changes must join the caller's core DB transaction. */
public interface MediaBindingPort {
    void validateBoundReferences(CurrentUser actor, List<Long> mediaIds, String targetType, long targetId);
    void validateAndBind(CurrentUser actor, List<Long> mediaIds, String targetType, long targetId);
    /** Recheck bound media safety/availability before making the parent resource public. */
    void validateExistingBindings(CurrentUser actor, String targetType, long targetId);
}
