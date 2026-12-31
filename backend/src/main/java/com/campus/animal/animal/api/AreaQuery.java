package com.campus.animal.animal.api;

import java.util.List;
import java.util.Optional;

/** Public area projections only; protected geographic data never crosses this port. */
public interface AreaQuery {
    record Area(long id, String publicName) {}
    List<Area> listPublic();
    Optional<Area> getPublic(long id);
}
