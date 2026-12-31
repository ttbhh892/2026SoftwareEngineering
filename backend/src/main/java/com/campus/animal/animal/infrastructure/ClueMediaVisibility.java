package com.campus.animal.animal.infrastructure;

import com.campus.animal.support.api.MediaVisibilityPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class ClueMediaVisibility implements MediaVisibilityPort {
    private final JdbcTemplate db;

    public ClueMediaVisibility(JdbcTemplate db) { this.db = db; }

    @Override
    public boolean canReadPublic(String targetType, long targetId) {
        if (!"ANIMAL_CLUE".equals(targetType)) return false;
        Integer count = db.queryForObject("""
                SELECT COUNT(*) FROM animal_clues c JOIN animals a ON a.id = c.animal_id
                WHERE c.id = ? AND c.status IN ('LINKED', 'CREATED_ANIMAL')
                  AND a.status NOT IN ('ARCHIVED', 'DECEASED')
                """, Integer.class, targetId);
        return count != null && count > 0;
    }
}
