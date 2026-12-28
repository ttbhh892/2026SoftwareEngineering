package com.campus.animal.auth;

import com.campus.animal.support.api.AuditPort;
import com.campus.animal.support.api.OutboxPort;
import com.campus.animal.support.web.BusinessException;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserAdministrationService {
    private final JdbcTemplate db;
    private final AccountLocks locks;
    private final AuditPort audit;
    private final OutboxPort outbox;

    UserAdministrationService(JdbcTemplate db, AccountLocks locks, AuditPort audit, OutboxPort outbox) {
        this.db = db;
        this.locks = locks;
        this.audit = audit;
        this.outbox = outbox;
    }

    record Command(@NotBlank @Size(max=1000) String reason, @NotNull @Min(0) Integer version) {}
    record Result(long id, String status, int version) {}
    record Account(long id, String username, String nickname, String status, int version, boolean admin) {}
    record Entry(String action, String reason, String operator, Instant createdAt) {}
    record Page<T>(List<T> items, int page, int size, long total) {}

    @Transactional(readOnly = true)
    public Page<Account> accounts(String keyword, String status, int page, int size) {
        validatePage(page, size);
        if (keyword.length() > 40 || !Set.of("", "ACTIVE", "DISABLED").contains(status)) {
            throw new BusinessException("INVALID_REQUEST", "筛选条件无效", HttpStatus.BAD_REQUEST);
        }
        String filter = """
                FROM users u WHERE (?='' OR u.status=?)
                AND (LOCATE(?,u.username)>0 OR LOCATE(?,u.nickname)>0)
                """;
        long total = db.queryForObject("SELECT COUNT(*) " + filter, Long.class, status, status, keyword, keyword);
        var items = db.query("""
                SELECT u.id,u.username,u.nickname,u.status,u.version,
                EXISTS(SELECT 1 FROM user_roles ur JOIN roles r ON ur.role_id=r.id
                       WHERE ur.user_id=u.id AND r.code='ADMIN')
                """ + filter + " ORDER BY u.created_at DESC,u.id DESC LIMIT ? OFFSET ?",
                (rs, i) -> new Account(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getInt(5), rs.getBoolean(6)), status, status, keyword, keyword, size, (long) page * size);
        return new Page<>(items, page, size, total);
    }

    @Transactional(readOnly = true)
    public Page<Entry> history(long id, int page, int size) {
        validatePage(page, size);
        if (db.queryForList("SELECT id FROM users WHERE id=?", Long.class, id).isEmpty()) {
            throw new BusinessException("NOT_FOUND", "账号不存在", HttpStatus.NOT_FOUND);
        }
        String filter = " WHERE a.target_type='USER_STATUS' AND a.target_id=?";
        long total = db.queryForObject("SELECT COUNT(*) FROM audit_logs a" + filter, Long.class, id);
        var items = db.query("""
                SELECT a.action,a.reason,u.username,a.created_at FROM audit_logs a
                JOIN users u ON a.operator_id=u.id
                """ + filter + " ORDER BY a.created_at DESC,a.id DESC LIMIT ? OFFSET ?",
                (rs, i) -> new Entry(rs.getString(1), rs.getString(2), rs.getString(3),
                        rs.getTimestamp(4).toInstant()), id, size, (long) page * size);
        return new Page<>(items, page, size, total);
    }

    private void validatePage(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new BusinessException("INVALID_REQUEST", "分页参数错误", HttpStatus.BAD_REQUEST);
        }
    }

    @Transactional
    public Result change(Authentication authentication, long id, Command command, boolean disable, String trace) {
        var actor = locks.check(authentication, id, true);
        // A distinct, locked, active administrator always survives this transaction.
        if (actor.userId() == id) {
            throw new BusinessException("SELF_DISABLE", "不能修改自己的账号状态", HttpStatus.CONFLICT);
        }
        String status = disable ? "DISABLED" : "ACTIVE";
        String action = disable ? "DISABLE" : "RESTORE";
        if (db.update("UPDATE users SET status=?,version=version+1 WHERE id=? AND status=? AND version=?",
                status, id, disable ? "ACTIVE" : "DISABLED", command.version) != 1) {
            throw new BusinessException("STATE_CONFLICT", "账号状态已变化，请刷新", HttpStatus.CONFLICT);
        }
        db.update("DELETE FROM auth_sessions WHERE user_id=?", id);
        audit.record(new AuditPort.AuditRecord(actor.userId(), action, "USER_STATUS", id, status,
                command.reason.strip(), trace));
        outbox.append(new OutboxPort.DomainEvent(UUID.randomUUID().toString(), "auth.status-changed.v1",
                1, Instant.now(), trace, id, Map.of("status", status, "version", command.version + 1)));
        return new Result(id, status, command.version + 1);
    }
}
