package com.campus.animal.animal.domain;

public record ActivityArea(long id, String publicName, int privacyLevel) {
    public ActivityArea {
        if (id <= 0 || publicName == null || publicName.isBlank() || privacyLevel < 0)
            throw new IllegalArgumentException("Invalid activity area");
    }
}
