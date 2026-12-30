package com.campus.animal.animal;

import com.campus.animal.animal.domain.*;
import java.util.*;

/** Test-only repository: immutable snapshots and the same compare-and-set contract as MySQL. */
final class FakeClueRepository implements AnimalClueRepository {
    private final Map<Long,AnimalClue> rows=new HashMap<>();
    public synchronized Optional<AnimalClue> findById(long id) { return Optional.ofNullable(rows.get(id)); }
    public Optional<AnimalClue> lockById(long id) { return findById(id); }
    public synchronized void insert(AnimalClue clue) {
        if (rows.putIfAbsent(clue.id(),clue)!=null) throw new IllegalStateException("duplicate");
    }
    public synchronized boolean update(AnimalClue clue,int expected) {
        var old=rows.get(clue.id());
        if (old==null || old.version()!=expected) return false;
        rows.put(clue.id(),clue); return true;
    }
}
