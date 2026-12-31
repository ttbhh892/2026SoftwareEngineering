package com.campus.animal.animal.domain;

import java.util.Optional;

public interface AnimalClueRepository {
    Optional<AnimalClue> findById(long id);
    Optional<AnimalClue> lockById(long id);
    void insert(AnimalClue clue);
    boolean update(AnimalClue clue, int expectedVersion);
}
