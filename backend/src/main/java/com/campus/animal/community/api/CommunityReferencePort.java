package com.campus.animal.community.api;

import com.campus.animal.support.api.CurrentUser;
import java.util.List;

/** B: ANIMAL/RESCUE; D: ADOPTION. Implement in the owning domain, never read its tables here. */
public interface CommunityReferencePort {
    boolean supports(String type);
    /** Author may associate this resource with a PUBLIC post. Not merely permission to read private data. */
    Reference requirePublicReference(CurrentUser actor, String type, long id);
    /** Public-safe options only, filtered BEFORE pagination. */
    ReferencePage searchPublic(CurrentUser actor, String type, String query, int page, int size);
    record Reference(String type, long id, long animalId, String label) {}
    record ReferencePage(List<Reference> items, int page, int size, long total) {}
}
