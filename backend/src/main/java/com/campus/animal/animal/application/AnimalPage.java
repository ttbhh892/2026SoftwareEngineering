package com.campus.animal.animal.application;

import java.util.List;

public record AnimalPage<T>(List<T> items, int page, int size, long total) {
    public AnimalPage { items = List.copyOf(items); }
}
