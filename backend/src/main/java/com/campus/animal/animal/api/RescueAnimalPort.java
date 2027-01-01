package com.campus.animal.animal.api;
import com.campus.animal.support.api.CurrentUser;
public interface RescueAnimalPort {
    long requireAvailable(long id);
    long create(CurrentUser actor, long areaId, String species, String appearance, String displayName);
}
