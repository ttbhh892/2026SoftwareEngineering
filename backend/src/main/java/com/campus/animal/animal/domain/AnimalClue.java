package com.campus.animal.animal.domain;

import java.time.Instant;
import java.util.List;

public record AnimalClue(long id, long reporterId, long areaId, Long animalId, String appearance,
        Instant foundAt, ClueStatus status, int version, Long reviewerId, ReviewDecision recommendation,
        Long targetAnimalId, String note, Instant createdAt, Instant updatedAt, List<Long> mediaIds) {
    public AnimalClue {
        mediaIds = List.copyOf(mediaIds);
        if (id <= 0 || reporterId <= 0 || areaId <= 0 || version < 0 || appearance == null
                || appearance.isBlank() || foundAt == null || status == null
                || createdAt == null || updatedAt == null)
            throw new IllegalArgumentException("Invalid clue");
    }
    public static AnimalClue submitted(long id, long reporterId, long areaId, String appearance,
            Instant foundAt, List<Long> mediaIds, Instant now) {
        return new AnimalClue(id, reporterId, areaId, null, appearance, foundAt,
                ClueStatus.PENDING_VERIFICATION, 0, null, null, null, null, now, now, mediaIds);
    }
    public void requireVersion(int expected) {
        if (version != expected) throw new DomainViolation("VERSION_CONFLICT", "记录已更新，请刷新后重试");
    }
    public AnimalClue review(long actorId, boolean admin, ReviewDecision decision,
            Long target, String reason, Instant now) {
        if (status != ClueStatus.PENDING_VERIFICATION && status != ClueStatus.VERIFYING)
            throw new DomainViolation("STATE_CONFLICT", "当前线索不能核实");
        if (reviewerId != null && reviewerId != actorId && !admin)
            throw new DomainViolation("REVIEWER_CONFLICT", "线索已由其他志愿者领取");
        if (decision == null) throw new DomainViolation("INVALID_DECISION", "核实决定不能为空");
        if (decision == ReviewDecision.RECOMMEND_LINK_ANIMAL && (target == null || target <= 0))
            throw new DomainViolation("INVALID_TARGET", "关联建议必须指定动物");
        if (decision != ReviewDecision.RECOMMEND_LINK_ANIMAL && target != null)
            throw new DomainViolation("INVALID_TARGET", "该决定不能指定关联动物");
        if ((decision == ReviewDecision.REQUEST_MORE_INFO || decision == ReviewDecision.REJECT
                || decision == ReviewDecision.MARK_EXPIRED) && (reason == null || reason.isBlank()))
            throw new DomainViolation("REASON_REQUIRED", "处理原因不能为空");
        ClueStatus next = switch (decision) {
            case REQUEST_MORE_INFO -> ClueStatus.PENDING_SUPPLEMENT;
            case REJECT -> ClueStatus.REJECTED;
            case MARK_EXPIRED -> ClueStatus.EXPIRED;
            default -> ClueStatus.PENDING_APPROVAL;
        };
        return new AnimalClue(id, reporterId, areaId, null, appearance, foundAt, next, version + 1,
                actorId, decision, target, reason, createdAt, now, mediaIds);
    }
    public AnimalClue approve(ApprovalDecision decision, Long resolvedAnimalId, String reason, Instant now) {
        if (status != ClueStatus.PENDING_APPROVAL)
            throw new DomainViolation("STATE_CONFLICT", "线索没有待批准建议");
        if (decision == ApprovalDecision.RETURN_FOR_REVIEW) {
            if (reason == null || reason.isBlank()) throw new DomainViolation("REASON_REQUIRED", "退回原因不能为空");
            return new AnimalClue(id, reporterId, areaId, null, appearance, foundAt, ClueStatus.VERIFYING,
                    version + 1, reviewerId, recommendation, targetAnimalId, reason, createdAt, now, mediaIds);
        }
        if (decision == null) throw new DomainViolation("INVALID_DECISION", "批准决定不能为空");
        boolean create = decision == ApprovalDecision.APPROVE_CREATE_ANIMAL;
        if ((create && recommendation != ReviewDecision.RECOMMEND_CREATE_ANIMAL)
                || (!create && recommendation != ReviewDecision.RECOMMEND_LINK_ANIMAL)
                || resolvedAnimalId == null || resolvedAnimalId <= 0
                || (!create && !resolvedAnimalId.equals(targetAnimalId)))
            throw new DomainViolation("RECOMMENDATION_CONFLICT", "批准内容必须与核实建议一致");
        return new AnimalClue(id, reporterId, areaId, resolvedAnimalId, appearance, foundAt,
                create ? ClueStatus.CREATED_ANIMAL : ClueStatus.LINKED, version + 1,
                reviewerId, recommendation, targetAnimalId, reason, createdAt, now, mediaIds);
    }
}
