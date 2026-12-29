package com.campus.animal.auth;

import com.campus.animal.auth.api.UserAccessPort;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class UserAccessQuery implements UserAccessPort {
    private final JdbcTemplate db;

    UserAccessQuery(JdbcTemplate db) {
        this.db = db;
    }

    @Override
    @Transactional(readOnly = true)
    public UserAccess getAccess(long userId) {
        if (db.queryForObject("SELECT COUNT(*) FROM users WHERE id=? AND status='ACTIVE'",
                Integer.class, userId) == 0) {
            return new UserAccess(false, Set.of(), Set.of());
        }
        var roles = Set.copyOf(db.queryForList("""
                SELECT r.code FROM user_roles ur JOIN roles r ON r.id=ur.role_id WHERE ur.user_id=?
                """, String.class, userId));
        Set<String> capabilities = roles.contains("VOLUNTEER")
                ? Set.copyOf(db.queryForList("SELECT capability FROM volunteer_capabilities WHERE user_id=?",
                        String.class, userId))
                : Set.of();
        return new UserAccess(true, roles, capabilities);
    }
}
