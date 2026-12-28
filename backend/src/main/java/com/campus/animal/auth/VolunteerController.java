package com.campus.animal.auth;

import com.campus.animal.support.api.*;
import com.campus.animal.support.web.BusinessException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import org.springframework.security.core.Authentication;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class VolunteerController {
    private static final Set<String> TAGS = Set.of("FEEDING", "TRANSPORT", "MEDICAL_ASSIST", "FOSTER", "FOLLOW_UP");
    private final JdbcTemplate db;
    private final IdentityMapper identities;
    private final ObjectMapper json;
    private final AuditPort audit;
    private final AccountLocks locks;
    private final OutboxPort outbox;

    VolunteerController(JdbcTemplate db, IdentityMapper identities, ObjectMapper json,
            AuditPort audit, OutboxPort outbox, AccountLocks locks) {
        this.locks = locks;
        this.db = db;
        this.identities = identities;
        this.json = json;
        this.audit = audit;
        this.outbox = outbox;
    }

    record Apply(@NotEmpty @Size(max=5) List<@NotBlank String> capabilities,
                 @NotBlank @Size(max=1000) String reason) {}
    record Review(@NotBlank String decision, @NotBlank @Size(max=1000) String reason,
                  @NotNull @Min(0) Integer version) {}
    record Result(long id, String status, int version) {}
    record Application(long id, long applicantId, List<String> capabilities, String reason,
                       String status, String reviewReason, int version) {}

    @PostMapping("/volunteer-applications")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Result apply(Authentication authentication, @Valid @RequestBody Apply data,
            @RequestAttribute String requestId) throws JsonProcessingException {
        if (!TAGS.containsAll(data.capabilities) || new HashSet<>(data.capabilities).size() != data.capabilities.size()) {
            throw new BusinessException("INVALID_CAPABILITY", "能力标签无效或重复", HttpStatus.UNPROCESSABLE_ENTITY);
        }
        // Serialize concurrent submissions by the same applicant even when there is no prior application.
        var actor = (CurrentUser) authentication.getPrincipal();
        var user = locks.check(authentication, actor.userId(), false);
        if (user.hasRole("VOLUNTEER") || !db.queryForList("""
                SELECT id FROM volunteer_applications WHERE applicant_id=? AND status IN ('PENDING','APPROVED')
                """, Long.class, user.userId()).isEmpty()) {
            throw conflict();
        }
        long id = Ids.next();
        db.update("""
                INSERT INTO volunteer_applications(id,applicant_id,capabilities,reason,status)
                VALUES(?,?,?,?,'PENDING')
                """, id, user.userId(), json.writeValueAsString(data.capabilities), data.reason);
        audit.record(new AuditPort.AuditRecord(user.userId(), "APPLY", "VOLUNTEER_APPLICATION",
                id, "PENDING", null, requestId));
        return new Result(id, "PENDING", 0);
    }

    @GetMapping("/volunteer-applications/me")
    public List<Application> mine(@AuthenticationPrincipal CurrentUser user) {
        return list("WHERE applicant_id=? ORDER BY created_at DESC,id DESC LIMIT 1", user.userId());
    }

    record PendingPage(List<Application> items, int page, int size, long total) {}

    @GetMapping("/admin/volunteer-applications")
    @Transactional(readOnly = true)
    public PendingPage pending(@RequestParam(defaultValue="0") int page,
            @RequestParam(defaultValue="20") int size, @RequestParam(defaultValue="createdAt,desc") String sort) {
        if (page < 0 || size < 1 || size > 100 || !Set.of("createdAt,asc", "createdAt,desc").contains(sort)) {
            throw new BusinessException("INVALID_REQUEST", "分页参数错误", HttpStatus.BAD_REQUEST);
        }
        String order = sort.endsWith(",asc") ? "created_at,id" : "created_at DESC,id DESC";
        long count = db.queryForObject("SELECT COUNT(*) FROM volunteer_applications WHERE status='PENDING'", Long.class);
        return new PendingPage(list("WHERE status='PENDING' ORDER BY " + order + " LIMIT ? OFFSET ?",
                size, (long) page * size), page, size, count);
    }

    private List<Application> list(String clause, Object... args) {
        return db.query("""
                SELECT id,applicant_id,capabilities,reason,status,review_reason,version
                FROM volunteer_applications
                """ + clause, (rs, i) -> new Application(rs.getLong(1), rs.getLong(2), tags(rs.getString(3)),
                        rs.getString(4), rs.getString(5), rs.getString(6), rs.getInt(7)), args);
    }

    @PostMapping("/admin/volunteer-applications/{id}/review")
    @Transactional
    public Result review(@PathVariable long id, Authentication authentication,
            @Valid @RequestBody Review review, @RequestAttribute String requestId) {
        var actor = (CurrentUser) authentication.getPrincipal();
        var admin = locks.check(authentication, actor.userId(), true);
        String status = switch (review.decision) {
            case "APPROVE" -> "APPROVED";
            case "REJECT" -> "REJECTED";
            default -> throw new BusinessException("INVALID_DECISION", "仅支持通过或拒绝", HttpStatus.UNPROCESSABLE_ENTITY);
        };
        if (db.update("""
                UPDATE volunteer_applications SET status=?,reviewer_id=?,review_reason=?,version=version+1
                WHERE id=? AND status='PENDING' AND version=?
                """, status, admin.userId(), review.reason, id, review.version) != 1) {
            throw conflict();
        }
        var application = list("WHERE id=?", id).get(0);
        if (application.applicantId == admin.userId()) {
            throw new BusinessException("SELF_REVIEW", "不能审核本人申请", HttpStatus.FORBIDDEN);
        }
        if (status.equals("APPROVED")) {
            if (identities.grant(application.applicantId, "VOLUNTEER") != 1) throw conflict();
            for (String tag : application.capabilities) {
                db.update("INSERT INTO volunteer_capabilities(user_id,capability) VALUES(?,?)",
                        application.applicantId, tag);
            }
        }
        audit.record(new AuditPort.AuditRecord(admin.userId(), review.decision, "VOLUNTEER_APPLICATION",
                id, status, review.reason, requestId));
        outbox.append(new OutboxPort.DomainEvent(UUID.randomUUID().toString(), "volunteer.application-reviewed.v1",
                1, Instant.now(), requestId, application.applicantId, Map.of("applicationId", id, "status", status)));
        return new Result(id, status, application.version);
    }

    private List<String> tags(String value) {
        try {
            return json.readValue(value, new TypeReference<List<String>>() {});
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private BusinessException conflict() {
        return new BusinessException("STATE_CONFLICT", "申请已存在或状态已变化", HttpStatus.CONFLICT);
    }
}
