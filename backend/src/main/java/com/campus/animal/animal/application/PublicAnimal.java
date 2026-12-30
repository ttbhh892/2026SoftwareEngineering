package com.campus.animal.animal.application;

import com.campus.animal.animal.domain.AnimalStatus;
import com.campus.animal.animal.domain.Species;

/** Explicit allow-list shared by list and detail; never serialize the persisted aggregate. */
public record PublicAnimal(long id, String displayName, Species species, String appearance,
        String areaName, AnimalStatus status) {}
