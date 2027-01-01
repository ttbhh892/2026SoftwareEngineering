package com.campus.animal.rescue.domain;
import java.util.Set;
public enum RescueCaseStatus {
    PENDING_ASSESSMENT, PENDING_DISPATCH, IN_PROGRESS, WAITING_EXTERNAL, MEDICAL, RECOVERING, RESOLVED, CANCELLED, REOPENED;
    /** Only assessed, non-cancelled events may be linked in a public community post. */
    public boolean isCommunityReferenceable() {
        return switch (this) {
            case PENDING_DISPATCH, IN_PROGRESS, WAITING_EXTERNAL, MEDICAL, RECOVERING, RESOLVED, REOPENED -> true;
            case PENDING_ASSESSMENT, CANCELLED -> false;
        };
    }
    public boolean canTransitionTo(RescueCaseStatus next) {
        return switch(this) {
            case PENDING_ASSESSMENT, REOPENED -> next==PENDING_DISPATCH;
            case PENDING_DISPATCH -> Set.of(IN_PROGRESS,CANCELLED).contains(next);
            case IN_PROGRESS -> Set.of(WAITING_EXTERNAL,MEDICAL,RECOVERING,RESOLVED,CANCELLED).contains(next);
            case WAITING_EXTERNAL -> next==IN_PROGRESS;
            case MEDICAL -> next==RECOVERING;
            case RECOVERING -> next==RESOLVED;
            case RESOLVED -> next==REOPENED;
            case CANCELLED -> false;
        };
    }
}
