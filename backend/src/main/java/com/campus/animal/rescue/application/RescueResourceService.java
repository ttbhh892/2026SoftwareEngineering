package com.campus.animal.rescue.application;

import com.campus.animal.rescue.domain.ResourceRequest;
import com.campus.animal.rescue.infrastructure.RescueRepository;
import com.campus.animal.support.api.AuditPort;
import com.campus.animal.support.api.CurrentUser;
import com.campus.animal.support.api.IdempotencyPort;
import com.campus.animal.support.api.OutboxPort;
import com.campus.animal.support.web.BusinessException;
import jakarta.validation.constraints.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.function.Supplier;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class RescueResourceService {
    public enum Category { VEHICLE, CAGE, MEDICINE, EXPENSE, OTHER }
    public record Apply(@NotNull Category category, @NotNull @Positive Integer quantity,
                        @NotBlank @Size(max=1000) String purpose) {}
    public record Review(@NotNull ResourceRequest.Decision decision, @NotNull @Min(0) Integer quantity,
                         @NotBlank @Size(max=1000) String reason, @NotNull @Min(0) Integer version) {}
    public record Usage(@NotNull ResourceRequest.Usage action, @NotNull @Positive Integer quantity,
                        @NotBlank @Size(max=1000) String reason, @NotNull @Min(0) Integer version) {}
    public record Close(@NotBlank @Size(max=1000) String reason, @NotNull @Min(0) Integer version) {}
    private record Rescue(long id, long ownerId, String status) {
        boolean open() { return !Set.of("PENDING_ASSESSMENT", "RESOLVED", "CANCELLED").contains(status); }
    }
    private record Entry(long id, long caseId, ResourceRequest state, Map<String,Object> view) {}

    private final JdbcTemplate db;
    private final AuditPort audit;
    private final OutboxPort outbox;
    private final IdempotencyPort idempotency;
    private final SecureRandom ids = new SecureRandom();

    public RescueResourceService(RescueRepository repo, AuditPort audit, OutboxPort outbox, IdempotencyPort idempotency) {
        this.db = repo.jdbc();
        this.audit = audit;
        this.outbox = outbox;
        this.idempotency = idempotency;
    }

    public RescueCommands.Ref apply(CurrentUser actor, long caseId, Apply input, String key, String requestId) {
        requireStaff(actor);
        if (key == null || key.length() < 8 || key.length() > 80 || key.isBlank()) {
            throw error("INVALID_REQUEST", "幂等键长度应为8至80", HttpStatus.BAD_REQUEST);
        }
        return idempotency.execute(new IdempotencyPort.IdempotencyContext(actor.userId(), "rescue-resource:" + caseId,
                key, digest(input), Duration.ofDays(1), RescueCommands.Ref.class, 201), () -> {
            Rescue rescue = rescue(caseId, true);
            if (!mayApply(actor, rescue)) throw forbidden();
            requireOpen(rescue);
            ResourceRequest state = ResourceRequest.submit(actor.userId(), input.quantity());
            long id = ids.nextLong(1, 1L << 53);
            db.update("""
                    INSERT INTO rescue_resource_requests(id,case_id,applicant_id,category,purpose,requested_quantity,status)
                    VALUES(?,?,?,?,?,?,?)
                    """, id, caseId, actor.userId(), input.category().name(), input.purpose(), state.requestedQuantity(), state.status().name());
            record(actor, rescue, id, state, "APPLY", input.quantity(), input.purpose(), requestId);
            return new RescueCommands.Ref(id);
        });
    }

    public RescueCommands.Status review(CurrentUser actor, long id, Review input, String requestId) {
        if (!actor.hasRole("ADMIN")) throw forbidden();
        Rescue rescue = lockCase(id);
        Entry entry = entry(id, true);
        if (input.decision() == ResourceRequest.Decision.APPROVE) requireOpen(rescue);
        ResourceRequest next = transition(() -> entry.state().review(actor.userId(), input.decision(), input.quantity(), input.reason(), input.version()));
        return update(actor, rescue, entry, next, input.decision().name(), input.quantity(), input.reason(), requestId);
    }

    public RescueCommands.Status usage(CurrentUser actor, long id, Usage input, String requestId) {
        requireStaff(actor);
        Rescue rescue = lockCase(id);
        Entry entry = entry(id, true);
        requireOperator(actor, entry);
        if (input.action() == ResourceRequest.Usage.USE) requireOpen(rescue);
        ResourceRequest next = transition(() -> entry.state().recordUsage(input.action(), input.quantity(), input.reason(), input.version()));
        return update(actor, rescue, entry, next, input.action().name(), input.quantity(), input.reason(), requestId);
    }

    public RescueCommands.Status close(CurrentUser actor, long id, Close input, String requestId) {
        requireStaff(actor);
        Rescue rescue = lockCase(id);
        Entry entry = entry(id, true);
        requireOperator(actor, entry);
        ResourceRequest next = transition(() -> entry.state().closeRemaining(input.reason(), input.version()));
        return update(actor, rescue, entry, next, "CLOSE", 0, input.reason(), requestId);
    }

    @Transactional(readOnly=true)
    public Map<String,Object> list(CurrentUser actor, long caseId, int page, int size) {
        requireStaff(actor);
        Rescue rescue = rescue(caseId, false);
        if (page < 0 || size < 1 || size > 100) throw error("INVALID_REQUEST", "分页参数无效", HttpStatus.BAD_REQUEST);
        List<Object> args = new ArrayList<>();
        args.add(caseId);
        String from = " FROM rescue_resource_requests WHERE case_id=?";
        if (!manager(actor, rescue)) {
            from += " AND applicant_id=?";
            args.add(actor.userId());
        }
        Long total = db.queryForObject("SELECT COUNT(*)" + from, Long.class, args.toArray());
        var summary = db.queryForList("SELECT status,COUNT(*) AS count" + from + " GROUP BY status ORDER BY status", args.toArray());
        args.add(size);
        args.add((long) page * size);
        List<Long> pageIds = db.queryForList("SELECT id" + from + " ORDER BY created_at DESC,id DESC LIMIT ? OFFSET ?", Long.class, args.toArray());
        return Map.of("items", pageIds.stream().map(id -> view(actor, rescue, entry(id, false))).toList(),
                "page", page, "size", size, "total", total, "summary", summary,
                "canApply", rescue.open() && mayApply(actor, rescue));
    }

    @Transactional(readOnly=true)
    public Map<String,Object> detail(CurrentUser actor, long id) {
        requireStaff(actor);
        Entry entry = entry(id, false);
        Rescue rescue = rescue(entry.caseId(), false);
        if (!manager(actor, rescue) && actor.userId() != entry.state().applicantId()) throw missing();
        Map<String,Object> result = view(actor, rescue, entry);
        result.put("history", db.queryForList("""
                SELECT version,actor_id AS actorId,action,quantity,reason,status,created_at AS createdAt
                FROM rescue_resource_history WHERE resource_id=? ORDER BY version
                """, id));
        return result;
    }

    private Map<String,Object> view(CurrentUser actor, Rescue rescue, Entry entry) {
        ResourceRequest state = entry.state();
        var result = new LinkedHashMap<>(entry.view());
        result.put("outstandingQuantity", state.outstandingQuantity());
        result.put("canReview", actor.hasRole("ADMIN") && actor.userId() != state.applicantId()
                && state.status() == ResourceRequest.Status.PENDING_REVIEW);
        result.put("canApprove", rescue.open());
        result.put("canSettle", state.status() == ResourceRequest.Status.APPROVED
                && (actor.hasRole("ADMIN") || actor.userId() == state.applicantId()));
        result.put("canUse", rescue.open());
        return result;
    }

    private RescueCommands.Status update(CurrentUser actor, Rescue rescue, Entry entry, ResourceRequest next,
            String action, int quantity, String reason, String requestId) {
        int updated = db.update("""
                UPDATE rescue_resource_requests SET approved_quantity=?,used_quantity=?,returned_quantity=?,consumed_quantity=?,
                status=?,version=? WHERE id=? AND version=?
                """, next.approvedQuantity(), next.usedQuantity(), next.returnedQuantity(), next.consumedQuantity(),
                next.status().name(), next.version(), entry.id(), entry.state().version());
        if (updated != 1) throw conflict("资源申请已更新，请刷新后重试");
        record(actor, rescue, entry.id(), next, action, quantity, reason, requestId);
        return new RescueCommands.Status(entry.id(), next.status().name(), next.version());
    }

    private void record(CurrentUser actor, Rescue rescue, long id, ResourceRequest state, String action,
            int quantity, String reason, String requestId) {
        db.update("""
                INSERT INTO rescue_resource_history(resource_id,version,actor_id,action,quantity,reason,status)
                VALUES(?,?,?,?,?,?,?)
                """, id, state.version(), actor.userId(), action, quantity, reason, state.status().name());
        audit.record(new AuditPort.AuditRecord(actor.userId(), "RESCUE_RESOURCE_" + action, "RESCUE_RESOURCE",
                id, "SUCCESS", null, requestId));
        long recipient = action.equals("APPLY") ? rescue.ownerId() : state.applicantId();
        outbox.append(new OutboxPort.DomainEvent(UUID.randomUUID().toString(), "rescue.resource." + action.toLowerCase(Locale.ROOT) + ".v1",
                1, Instant.now(), requestId, recipient, Map.of("resourceId", id, "caseId", rescue.id(), "action", action)));
    }

    private Entry entry(long id, boolean lock) {
        return db.query("""
                SELECT id,case_id AS caseId,applicant_id AS applicantId,category,purpose,requested_quantity AS requestedQuantity,
                    approved_quantity AS approvedQuantity,used_quantity AS usedQuantity,returned_quantity AS returnedQuantity,
                    consumed_quantity AS consumedQuantity,status,version,created_at AS createdAt
                FROM rescue_resource_requests WHERE id=?
                """ + (lock ? " FOR UPDATE" : ""), new org.springframework.jdbc.core.ColumnMapRowMapper(), id).stream()
                .findFirst().map(row -> new Entry(id, (long) row.get("caseId"),
                        new ResourceRequest((long) row.get("applicantId"), (int) row.get("requestedQuantity"),
                                (int) row.get("approvedQuantity"), (int) row.get("usedQuantity"), (int) row.get("returnedQuantity"),
                                (int) row.get("consumedQuantity"), ResourceRequest.Status.valueOf((String) row.get("status")),
                                (int) row.get("version")), row)).orElseThrow(RescueResourceService::missing);
    }

    private Rescue lockCase(long id) { return rescue(entry(id, false).caseId(), true); }

    private Rescue rescue(long id, boolean lock) {
        return db.query("SELECT id,owner_id,status FROM rescue_cases WHERE id=?" + (lock ? " FOR UPDATE" : ""),
                (row, n) -> new Rescue(row.getLong(1), row.getLong(2), row.getString(3)), id)
                .stream().findFirst().orElseThrow(RescueResourceService::missing);
    }

    private boolean mayApply(CurrentUser actor, Rescue rescue) {
        if (manager(actor, rescue)) return true;
        return Boolean.TRUE.equals(db.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM task_participants p JOIN rescue_tasks t ON t.id=p.task_id
                    WHERE t.case_id=? AND p.user_id=? AND p.left_at IS NULL AND t.status NOT IN ('COMPLETED','CANCELLED'))
                """, Boolean.class, rescue.id(), actor.userId()));
    }

    private static boolean manager(CurrentUser actor, Rescue rescue) {
        return actor.hasRole("ADMIN") || actor.userId() == rescue.ownerId();
    }
    private static void requireStaff(CurrentUser actor) {
        if (!actor.hasRole("ADMIN") && !actor.hasRole("VOLUNTEER")) throw forbidden();
    }
    private static void requireOperator(CurrentUser actor, Entry entry) {
        if (!actor.hasRole("ADMIN") && actor.userId() != entry.state().applicantId()) throw forbidden();
    }
    private static void requireOpen(Rescue rescue) {
        if (!rescue.open()) throw conflict("事件当前无法新增或领用资源");
    }
    private static ResourceRequest transition(Supplier<ResourceRequest> action) {
        try { return action.get(); }
        catch (SecurityException ex) { throw error("FORBIDDEN", ex.getMessage(), HttpStatus.FORBIDDEN); }
        catch (IllegalStateException ex) { throw conflict(ex.getMessage()); }
        catch (IllegalArgumentException ex) { throw error("INVALID_REQUEST", ex.getMessage(), HttpStatus.UNPROCESSABLE_ENTITY); }
    }
    private static String digest(Apply input) {
        try {
            String value = input.category().name() + "\n" + input.quantity() + "\n" + input.purpose();
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }
    private static BusinessException missing() { return error("NOT_FOUND", "资源不存在", HttpStatus.NOT_FOUND); }
    private static BusinessException forbidden() { return error("FORBIDDEN", "无权操作救助资源", HttpStatus.FORBIDDEN); }
    private static BusinessException conflict(String message) { return error("STATE_CONFLICT", message, HttpStatus.CONFLICT); }
    private static BusinessException error(String code, String message, HttpStatus status) { return new BusinessException(code, message, status); }
}
