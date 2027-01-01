package com.campus.animal.animal.api;

import java.util.Collection;
import java.util.Set;

/** Public visibility facts for other domain modules, never the animal table or aggregate. */
public interface PublicAnimalReferenceQuery {
    Set<Long> publicIds(Collection<Long> animalIds);
    /** Recheck current visibility and hold a shared lock in the caller's transaction. */
    boolean lockPublic(long animalId);
}
