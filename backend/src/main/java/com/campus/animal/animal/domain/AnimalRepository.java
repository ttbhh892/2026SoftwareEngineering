package com.campus.animal.animal.domain;

import java.util.Optional;

public interface AnimalRepository {
    Optional<Animal> findById(long id);
    Optional<Animal> lockById(long id);
    void insert(Animal animal);
    boolean update(Animal animal, int expectedVersion);
}
