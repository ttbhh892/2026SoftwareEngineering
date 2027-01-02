package com.campus.animal.rescue.application;

import com.campus.animal.auth.api.UserAccessPort;
import com.campus.animal.rescue.infrastructure.RescueRepository;
import com.campus.animal.rescue.infrastructure.RescuePrivateFields;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.campus.animal.support.api.*;
import com.campus.animal.support.web.BusinessException;
import jakarta.validation.constraints.*;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** #40: task assignment and membership; progress and result review belong to #41. */
@Service
@Transactional
public class RescueTaskService {
    public enum TaskType { FIELD_CHECK, TRANSPORT, MEDICAL, SUPPLY, FOSTER, FOLLOW_UP }
    public enum Capability { FEEDING, TRANSPORT, MEDICAL_ASSIST, FOSTER, FOLLOW_UP }
    public enum PrivateScope { MANAGERS_ONLY, ACTIVE_PARTICIPANTS }
    public record Create(@NotNull TaskType taskType, @NotNull Capability requiredCapability,
            @Positive Long leaderId, @NotNull Instant deadline, @Size(max=1000) String goal, PrivateScope privateScope) {}
    public enum TaskStatus { WAITING, CLAIMED, IN_PROGRESS, PAUSED, PENDING_REVIEW, COMPLETED, CANCELLED }
    public record Assign(@NotNull @Positive Long volunteerId, @NotBlank @Size(max=1000) String reason,
            @NotNull @Min(0) Integer version) {}
    public record Leave(@NotBlank @Size(max=1000) String reason, @NotNull @Min(0) Integer version) {}

    private record Case(long id, long ownerId, String status) {}
    private record Task(long id, long caseId, String type, String capability, String goal,
            Instant deadline, Long leaderId, String status, int version, PrivateScope privateScope) {}
    private final RescueRepository repo;
    private final UserAccessPort access;
    private final AuditPort audit;
    private final OutboxPort outbox;
    private final RescuePrivateFields privacy;
    private final ObjectMapper json;
    private final SecureRandom ids = new SecureRandom();

    public RescueTaskService(RescueRepository repo, UserAccessPort access, AuditPort audit, OutboxPort outbox, RescuePrivateFields privacy, ObjectMapper json) {
        this.repo = repo;
        this.access = access;
        this.audit = audit;
        this.outbox = outbox;
        this.privacy = privacy;
        this.json = json;
    }

    public RescueCommands.Ref create(CurrentUser actor, long caseId, Create cmd, String requestId) {
        requireReviewer(actor);
        Case rescue = requireCase(caseId, true);
        if (!manager(actor, rescue)) throw forbidden();
        requireOpen(rescue);
        if (!cmd.deadline().isAfter(Instant.now())) throw invalid("截止时间必须在未来");
        Capability minimum = switch (cmd.taskType()) {
            case MEDICAL -> Capability.MEDICAL_ASSIST;
            case TRANSPORT -> Capability.TRANSPORT;
            case FOSTER -> Capability.FOSTER;
            default -> null;
        };
        if (minimum != null && minimum != cmd.requiredCapability()) throw invalid("所选任务类型需要对应的志愿者能力");
        if (cmd.leaderId() != null) requireQualified(cmd.leaderId(), cmd.requiredCapability().name());
        long taskId = id();
        String status = cmd.leaderId() == null ? "WAITING" : "CLAIMED";
        repo.jdbc().update("""
                INSERT INTO rescue_tasks(id,case_id,task_type,required_capability,goal,deadline,leader_id,status,private_scope,created_at,updated_at)
                VALUES(?,?,?,?,?,?,?,?,?,?,?)
                """, taskId, caseId, cmd.taskType().name(), cmd.requiredCapability().name(), cmd.goal(),
                Timestamp.from(cmd.deadline()), cmd.leaderId(), status,
                Objects.requireNonNullElse(cmd.privateScope(), PrivateScope.MANAGERS_ONLY).name(), now(), now());
        if (cmd.leaderId() != null) addParticipant(taskId, cmd.leaderId());
        record(actor, rescue, taskId, 0, "CREATE_TASK", status, cmd.leaderId(), null, requestId);
        return new RescueCommands.Ref(taskId);
    }

    public RescueCommands.Status join(CurrentUser actor, long taskId, String requestId) {
        requireReviewer(actor);
        Case rescue = lockParent(taskId);
        Task task = requireTask(taskId, true);
        requireOpen(rescue);
        if (!Set.of("WAITING", "CLAIMED", "IN_PROGRESS").contains(task.status())) throw conflict("任务当前不可加入");
        if (!task.deadline().isAfter(Instant.now())) throw conflict("任务已超过截止时间");
        requireQualified(actor.userId(), task.capability());
        // Serialized by the task row lock; a replay does not add another membership or event.
        if (isParticipantLocked(taskId, actor.userId())) return status(task);
        addParticipant(taskId, actor.userId());
        Long leader = task.leaderId();
        String next = task.status();
        if (next.equals("WAITING")) {
            leader = actor.userId();
            next = "CLAIMED";
        }
        return change(actor, rescue, task, next, leader, "JOIN_TASK", null, requestId);
    }

    public RescueCommands.Status leave(CurrentUser actor, long taskId, Leave cmd, String requestId) {
        requireReviewer(actor);
        Case rescue = lockParent(taskId);
        Task task = requireTask(taskId, true);
        requireOpen(rescue);
        if (ended(task)) throw conflict("任务已结束");
        requireVersion(task, cmd.version());
        if (!isParticipantLocked(taskId, actor.userId())) throw forbidden();
        repo.jdbc().update("UPDATE task_participants SET left_at=?,leave_reason=? WHERE task_id=? AND user_id=? AND left_at IS NULL",
                now(), cmd.reason(), taskId, actor.userId());
        Long leader = task.leaderId();
        String next = task.status();
        if (Objects.equals(leader, actor.userId())) {
            leader = repo.jdbc().queryForList("""
                    SELECT user_id FROM task_participants WHERE task_id=? AND left_at IS NULL
                    ORDER BY joined_at,id FOR UPDATE
                    """, Long.class, taskId).stream().filter(user -> qualified(user, task.capability())).findFirst().orElse(null);
        }
        if (leader == null && next.equals("CLAIMED")) next = "WAITING";
        if (leader == null && next.equals("IN_PROGRESS")) next = "PAUSED";
        return change(actor, rescue, task, next, leader, "LEAVE_TASK", cmd.reason(), requestId);
    }

    public RescueCommands.Status assign(CurrentUser actor, long taskId, Assign cmd, String requestId) {
        if (!actor.hasRole("ADMIN")) throw forbidden();
        Case rescue = lockParent(taskId);
        Task task = requireTask(taskId, true);
        requireOpen(rescue);
        requireVersion(task, cmd.version());
        if (!task.status().equals("PAUSED")) throw conflict("只有暂停的任务可以安排接手");
        requireQualified(cmd.volunteerId(), task.capability());
        if (Objects.equals(task.leaderId(), cmd.volunteerId())) return status(task);
        if (!isParticipantLocked(taskId, cmd.volunteerId())) addParticipant(taskId, cmd.volunteerId());
        return change(actor, rescue, task, "PAUSED", cmd.volunteerId(), "ASSIGN_TASK", cmd.reason(), requestId);
    }

    public RescueCommands.Status pause(CurrentUser actor, long taskId, Leave cmd, String requestId) {
        requireReviewer(actor);
        Case rescue = lockParent(taskId);
        Task task = requireTask(taskId, true);
        requireOpen(rescue);
        requireVersion(task, cmd.version());
        if (!task.status().equals("IN_PROGRESS")) throw conflict("只有执行中的任务可以暂停");
        if (!Objects.equals(task.leaderId(), actor.userId()) || !isParticipantLocked(taskId, actor.userId())) throw forbidden();
        return change(actor, rescue, task, "PAUSED", task.leaderId(), "PAUSE_TASK", cmd.reason(), requestId);
    }

    public RescueCommands.Status cancel(CurrentUser actor, long taskId, Leave cmd, String requestId) {
        if (!actor.hasRole("ADMIN")) throw forbidden();
        Case rescue = lockParent(taskId);
        Task task = requireTask(taskId, true);
        requireOpen(rescue);
        requireVersion(task, cmd.version());
        if (ended(task)) throw conflict("任务已结束");
        return change(actor, rescue, task, "CANCELLED", task.leaderId(), "CANCEL_TASK", cmd.reason(), requestId);
    }

    public RescueCommands.Status begin(CurrentUser actor, long taskId, Leave cmd, boolean resume, String requestId) {
        requireReviewer(actor);
        if (resume && !actor.hasRole("ADMIN")) throw forbidden();
        Case rescue = lockParent(taskId);
        Task task = requireTask(taskId, true);
        requireOpen(rescue);
        requireVersion(task, cmd.version());
        if (!task.status().equals(resume ? "PAUSED" : "CLAIMED")) throw conflict("任务状态不允许执行");
        if (!resume && !Objects.equals(task.leaderId(), actor.userId())) throw forbidden();
        if (task.leaderId() == null || !isParticipantLocked(taskId, task.leaderId())
                || !qualified(task.leaderId(), task.capability())) throw conflict("需要一名合格且在岗的负责人");
        return change(actor, rescue, task, "IN_PROGRESS", task.leaderId(),
                resume ? "RESUME_TASK" : "START_TASK", cmd.reason(), requestId);
    }

    @Transactional(readOnly=true)
    public Map<String,Object> list(CurrentUser actor, long caseId, int page, int size, TaskStatus status, boolean mine) {
        requireReviewer(actor);
        Case rescue = requireCase(caseId, false);
        if (page < 0 || size < 1 || size > 100) throw new BusinessException("INVALID_REQUEST", "分页参数无效", HttpStatus.BAD_REQUEST);
        String source = " FROM rescue_tasks t WHERE case_id=?";
        List<Object> args = new ArrayList<>();
        args.add(caseId);
        if (status != null) {
            source += " AND t.status=?";
            args.add(status.name());
        }
        if (mine) {
            source += " AND EXISTS (SELECT 1 FROM task_participants p WHERE p.task_id=t.id AND p.user_id=?)";
            args.add(actor.userId());
        }
        Long total = repo.jdbc().queryForObject("SELECT COUNT(*)" + source, Long.class, args.toArray());
        args.add(size);
        args.add((long) page * size);
        List<Long> items = repo.jdbc().queryForList("SELECT t.id" + source + " ORDER BY t.created_at DESC,t.id DESC LIMIT ? OFFSET ?",
                Long.class, args.toArray());
        return Map.of("items", items.stream().map(id -> view(actor, requireTask(id, false), rescue, false)).toList(),
                "page", page, "size", size, "canManage", manager(actor, rescue) && open(rescue), "total", total);
    }

    @Transactional(readOnly=true)
    public Map<String,Object> detail(CurrentUser actor, long taskId) {
        requireReviewer(actor);
        Task task = requireTask(taskId, false);
        return view(actor, task, requireCase(task.caseId(), false), true);
    }

    private Map<String,Object> view(CurrentUser actor, Task task, Case rescue, boolean includeHistory) {
        long taskId = task.id();
        boolean joined = isParticipant(taskId, actor.userId());
        boolean canManage = manager(actor, rescue);
        boolean eligible = qualified(actor.userId(), task.capability());
        boolean canSeeDetails = canManage || joined && eligible;
        boolean active = open(rescue) && !ended(task);
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("id", task.id()); result.put("caseId", task.caseId()); result.put("taskType", task.type());
        result.put("requiredCapability", task.capability()); result.put("deadline", task.deadline());
        result.put("status", task.status()); result.put("version", task.version()); result.put("joined", joined);
        result.put("canJoin", !joined && Set.of("WAITING", "CLAIMED", "IN_PROGRESS").contains(task.status())
                && task.deadline().isAfter(Instant.now()) && active && eligible);
        result.put("canLeave", joined && active);
        result.put("canAssign", actor.hasRole("ADMIN") && active && task.status().equals("PAUSED"));
        result.put("canStart", active && joined && eligible && task.status().equals("CLAIMED")
                && Objects.equals(task.leaderId(), actor.userId()));
        result.put("canResume", actor.hasRole("ADMIN") && active && task.status().equals("PAUSED") && task.leaderId() != null);
        result.put("canPause", active && joined && task.status().equals("IN_PROGRESS")
                && Objects.equals(task.leaderId(), actor.userId()));
        result.put("canCancel", actor.hasRole("ADMIN") && active);
        result.put("participantCount", repo.jdbc().queryForObject("SELECT COUNT(*) FROM task_participants WHERE task_id=? AND left_at IS NULL", Long.class, taskId));
        if (canSeeDetails) {
            result.put("goal", task.goal()); result.put("leaderId", task.leaderId());
        }
        if (includeHistory) {
            result.put("participants", repo.jdbc().queryForList("""
                    SELECT id,user_id AS userId,joined_at AS joinedAt,left_at AS leftAt,leave_reason AS leaveReason
                    FROM task_participants WHERE task_id=? AND (user_id=? OR ?) ORDER BY joined_at,id
                    """, taskId, actor.userId(), canManage));
            result.put("history", repo.jdbc().queryForList("""
                    SELECT resulting_version AS version,operator_id AS operatorId,action,status,leader_id AS leaderId,reason,created_at AS createdAt
                    FROM rescue_task_history WHERE task_id=? AND (operator_id=? OR ?) ORDER BY resulting_version
                    """, taskId, actor.userId(), canManage));
            if (canManage || (joined && eligible && active && task.privateScope() == PrivateScope.ACTIVE_PARTICIPANTS)) {
                Long clueId = repo.jdbc().queryForObject("SELECT clue_id FROM rescue_cases WHERE id=?", Long.class, rescue.id());
                if (clueId != null) repo.find(clueId, false).filter(clue -> clue.privateData() != null).ifPresent(clue ->
                        result.put("privateDetails", privateDetails(clue.privateData(), clue.id())));
            }
        }
        return result;
    }

    private Map<String,String> privateDetails(String ciphertext, long clueId) {
        try {
            return json.readValue(privacy.open(ciphertext, clueId), new TypeReference<>() {});
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Invalid rescue private details", ex);
        }
    }

    private RescueCommands.Status change(CurrentUser actor, Case rescue, Task task, String status, Long leader,
            String action, String reason, String requestId) {
        int changed = repo.jdbc().update("UPDATE rescue_tasks SET status=?,leader_id=?,version=version+1,updated_at=? WHERE id=? AND version=?",
                status, leader, now(), task.id(), task.version());
        if (changed != 1) throw conflict("任务已更新，请刷新后重试");
        int version = task.version()+1;
        record(actor, rescue, task.id(), version, action, status, leader, reason, requestId);
        return new RescueCommands.Status(task.id(), status, version);
    }

    private void record(CurrentUser actor, Case rescue, long task, int version, String action, String status,
            Long leader, String reason, String requestId) {
        repo.jdbc().update("""
                INSERT INTO rescue_task_history(task_id,resulting_version,operator_id,action,status,leader_id,reason,created_at)
                VALUES(?,?,?,?,?,?,?,?)
                """, task, version, actor.userId(), action, status, leader, reason, now());
        audit.record(new AuditPort.AuditRecord(actor.userId(), action, "RESCUE_TASK", task, "SUCCESS", null, requestId));
        outbox.append(new OutboxPort.DomainEvent(UUID.randomUUID().toString(), "rescue."+action.toLowerCase(Locale.ROOT)+".v1",
                1, Instant.now(), requestId, rescue.ownerId(), Map.of("resourceId", task, "caseId", rescue.id(), "action", action)));
    }

    private void addParticipant(long task, long user) {
        repo.jdbc().update("INSERT INTO task_participants(id,task_id,user_id,joined_at) VALUES(?,?,?,?)", id(), task, user, now());
    }

    private boolean isParticipant(long task, long user) {
        return repo.jdbc().queryForObject("SELECT COUNT(*) FROM task_participants WHERE task_id=? AND user_id=? AND left_at IS NULL",
                Integer.class, task, user) > 0;
    }

    private boolean isParticipantLocked(long task, long user) {
        return !repo.jdbc().queryForList("SELECT id FROM task_participants WHERE task_id=? AND user_id=? AND left_at IS NULL FOR UPDATE",
                Long.class, task, user).isEmpty();
    }

    private Task requireTask(long task, boolean lock) {
        return repo.jdbc().query("SELECT * FROM rescue_tasks WHERE id=?"+(lock?" FOR UPDATE":""), (r,n) -> new Task(
                r.getLong("id"), r.getLong("case_id"), r.getString("task_type"), r.getString("required_capability"),
                r.getString("goal"), r.getTimestamp("deadline").toInstant(), (Long)r.getObject("leader_id"),
                r.getString("status"), r.getInt("version"), PrivateScope.valueOf(r.getString("private_scope"))), task).stream().findFirst().orElseThrow(RescueTaskService::missing);
    }

    private Case requireCase(long caseId, boolean lock) {
        return repo.jdbc().query("SELECT id,owner_id,status FROM rescue_cases WHERE id=?"+(lock?" FOR UPDATE":""),
                (r,n) -> new Case(r.getLong("id"), r.getLong("owner_id"), r.getString("status")), caseId)
                .stream().findFirst().orElseThrow(RescueTaskService::missing);
    }

    private Case lockParent(long task) {
        return requireCase(requireTask(task, false).caseId(), true);
    }

    private boolean qualified(long user, String capability) {
        var current = access.getAccess(user);
        return current.active() && current.roles().contains("VOLUNTEER") && current.capabilities().contains(capability);
    }
    private void requireQualified(long user, String capability) {
        if (!qualified(user, capability)) throw invalid("志愿者不具备所需能力或账号已停用");
    }
    private static boolean manager(CurrentUser actor, Case rescue) {
        return actor.hasRole("ADMIN") || actor.hasRole("VOLUNTEER") && actor.userId()==rescue.ownerId();
    }
    private static void requireReviewer(CurrentUser actor) {
        if (actor == null || !(actor.hasRole("ADMIN") || actor.hasRole("VOLUNTEER"))) throw forbidden();
    }
    private static void requireOpen(Case rescue) {
        if (!open(rescue)) throw conflict("事件未进入可执行阶段或已结束");
    }
    private static boolean ended(Task task) {
        return Set.of("COMPLETED", "CANCELLED").contains(task.status());
    }
    private static boolean open(Case rescue) {
        return !Set.of("PENDING_ASSESSMENT", "RESOLVED", "CANCELLED").contains(rescue.status());
    }
    private static void requireVersion(Task task, int version) {
        if (task.version() != version) throw conflict("任务已更新，请刷新后重试");
    }
    private static RescueCommands.Status status(Task task) { return new RescueCommands.Status(task.id(), task.status(), task.version()); }
    private long id() { return ids.nextLong(1,1L<<53); }
    private static Timestamp now() { return Timestamp.from(Instant.now()); }
    private static BusinessException invalid(String message) { return new BusinessException("INVALID_REQUEST", message, HttpStatus.UNPROCESSABLE_ENTITY); }
    private static BusinessException conflict(String message) { return new BusinessException("STATE_CONFLICT", message, HttpStatus.CONFLICT); }
    private static BusinessException forbidden() { return new BusinessException("FORBIDDEN", "无权操作救助任务", HttpStatus.FORBIDDEN); }
    private static BusinessException missing() { return new BusinessException("NOT_FOUND", "资源不存在", HttpStatus.NOT_FOUND); }
}
