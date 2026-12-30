package com.campus.animal.animal.infrastructure;

import com.campus.animal.animal.domain.*;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class MyBatisClueRepository implements AnimalClueRepository {
    private final ClueMapper mapper;
    private final ObjectMapper json;
    public MyBatisClueRepository(ClueMapper mapper, ObjectMapper json) { this.mapper = mapper; this.json = json; }
    public Optional<AnimalClue> findById(long id) { return Optional.ofNullable(mapper.find(id)).map(this::decode); }
    public Optional<AnimalClue> lockById(long id) { return Optional.ofNullable(mapper.lock(id)).map(this::decode); }
    public void insert(AnimalClue clue) { mapper.insert(encode(clue)); }
    public boolean update(AnimalClue clue, int expectedVersion) { return mapper.update(encode(clue), expectedVersion) == 1; }
    public AnimalClue decode(ClueRow r) {
        try {
            List<Long> media = json.readValue(r.mediaIds(), new TypeReference<List<Long>>() {});
            return new AnimalClue(r.id(), r.reporterId(), r.areaId(), r.animalId(), r.appearance(), r.foundAt(),
                    ClueStatus.valueOf(r.status()), r.version(), r.reviewerId(),
                    r.recommendation() == null ? null : ReviewDecision.valueOf(r.recommendation()),
                    r.targetAnimalId(), r.note(), r.createdAt(), r.updatedAt(), media);
        } catch (java.io.IOException ex) { throw new IllegalStateException("Invalid stored media references", ex); }
    }
    private ClueRow encode(AnimalClue c) {
        try {
            return new ClueRow(c.id(),c.reporterId(),c.areaId(),c.animalId(),c.appearance(),c.foundAt(),
                    c.status().name(),c.version(),c.reviewerId(),
                    c.recommendation() == null ? null : c.recommendation().name(),c.targetAnimalId(),c.note(),
                    c.createdAt(),c.updatedAt(),json.writeValueAsString(c.mediaIds()));
        } catch (java.io.IOException ex) { throw new IllegalStateException("Invalid media references", ex); }
    }
}
