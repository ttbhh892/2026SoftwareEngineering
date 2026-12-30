package com.campus.animal.animal.infrastructure;

import com.campus.animal.animal.api.AreaQuery;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class DatabaseAreaQuery implements AreaQuery {
    private final AnimalMapper mapper;
    public DatabaseAreaQuery(AnimalMapper mapper) { this.mapper = mapper; }
    public List<Area> listPublic() { return mapper.listAreas(); }
    public Optional<Area> getPublic(long id) { return Optional.ofNullable(mapper.area(id)); }
}
