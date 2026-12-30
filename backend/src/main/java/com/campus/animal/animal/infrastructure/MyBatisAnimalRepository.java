package com.campus.animal.animal.infrastructure;

import com.campus.animal.animal.domain.*;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class MyBatisAnimalRepository implements AnimalRepository {
    private final AnimalMapper mapper;
    public MyBatisAnimalRepository(AnimalMapper mapper) { this.mapper = mapper; }
    public Optional<Animal> findById(long id) { return Optional.ofNullable(mapper.find(id)); }
    public Optional<Animal> lockById(long id) { return Optional.ofNullable(mapper.lock(id)); }
    public void insert(Animal animal) { mapper.insert(animal); }
    public boolean update(Animal animal, int expectedVersion) { return mapper.update(animal, expectedVersion) == 1; }
}
