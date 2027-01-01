package com.campus.animal.animal.infrastructure;

import com.campus.animal.support.api.MediaVisibilityPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class ClueMediaVisibility implements MediaVisibilityPort {
    private final JdbcTemplate db;

    public ClueMediaVisibility(JdbcTemplate db) { this.db = db; }

    @Override
    public boolean canReadAuthenticated(com.campus.animal.support.api.CurrentUser actor,String type,long id) {
        if(!"ANIMAL_CLUE".equals(type)) return false;
        if(actor.hasRole("ADMIN")) return db.queryForObject("SELECT COUNT(*) FROM animal_clues WHERE id=?",Integer.class,id)>0;
        if(!actor.hasRole("VOLUNTEER")) return false;
        return db.queryForObject("SELECT COUNT(*) FROM animal_clues WHERE id=? AND (reviewer_id=? OR (status='PENDING_VERIFICATION' AND reviewer_id IS NULL))",Integer.class,id,actor.userId())>0;
    }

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
