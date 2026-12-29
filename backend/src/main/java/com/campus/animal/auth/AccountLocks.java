package com.campus.animal.auth;

import com.campus.animal.support.api.CurrentUser;
import com.campus.animal.support.web.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
class AccountLocks {
    private final JdbcTemplate db;

    AccountLocks(JdbcTemplate db) {
        this.db = db;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public CurrentUser check(Authentication authentication, long target, boolean admin) {
        var actor = (CurrentUser) authentication.getPrincipal();
        long id = actor.userId();
        // All status transitions lock accounts in the same order, then sessions.
        lock(Math.min(id, target));
        if (id != target) lock(Math.max(id, target));
        var roles = db.queryForList("""
                SELECT r.code FROM auth_sessions s JOIN users u ON s.user_id=u.id
                JOIN user_roles ur ON ur.user_id=u.id JOIN roles r ON r.id=ur.role_id
                WHERE u.id=? AND u.status='ACTIVE' AND s.session_id=?
                AND s.expires_at>CURRENT_TIMESTAMP FOR SHARE
                """, String.class, id, authentication.getDetails());
        if (roles.isEmpty()) {
            throw new BusinessException("UNAUTHENTICATED", "会话已失效", HttpStatus.UNAUTHORIZED);
        }
        if (admin && !roles.contains("ADMIN")) {
            throw new BusinessException("FORBIDDEN", "权限不足", HttpStatus.FORBIDDEN);
        }
        return actor;
    }

    private void lock(long id) {
        if (db.queryForList("SELECT id FROM users WHERE id=? FOR UPDATE", Long.class, id).isEmpty()) {
            throw new BusinessException("NOT_FOUND", "账号不存在", HttpStatus.NOT_FOUND);
        }
    }
}
