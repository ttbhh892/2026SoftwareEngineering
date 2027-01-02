package com.campus.animal.rescue.domain;

import java.util.Objects;

/** Quantity and state rules for rescue resource requests. */
public record ResourceRequest(long applicantId, int requestedQuantity, int approvedQuantity,
        int usedQuantity, int returnedQuantity, int consumedQuantity, Status status, int version) {
    public enum Status { PENDING_REVIEW, APPROVED, REJECTED, CLOSED }
    public enum Decision { APPROVE, REJECT }
    public enum Usage { USE, RETURN, CONSUME }

    public ResourceRequest {
        Objects.requireNonNull(status, "status");
        if (applicantId <= 0 || requestedQuantity <= 0 || approvedQuantity < 0 || approvedQuantity > requestedQuantity
                || usedQuantity < 0 || usedQuantity > approvedQuantity || returnedQuantity < 0 || consumedQuantity < 0
                || (long)returnedQuantity+consumedQuantity > usedQuantity || version < 0) {
            throw new IllegalArgumentException("资源数量、申请人或版本无效");
        }
        if ((status == Status.PENDING_REVIEW || status == Status.REJECTED) && approvedQuantity != 0
                || (status == Status.APPROVED || status == Status.CLOSED) && approvedQuantity == 0
                || status == Status.CLOSED && outstandingQuantity(usedQuantity, returnedQuantity, consumedQuantity) != 0) {
            throw new IllegalArgumentException("资源状态与数量不一致");
        }
    }

    public static ResourceRequest submit(long applicantId, int quantity) {
        return new ResourceRequest(applicantId,quantity,0,0,0,0,Status.PENDING_REVIEW,0);
    }

    public ResourceRequest review(long reviewerId, Decision decision, int quantity, String reason, int expectedVersion) {
        requireVersion(expectedVersion);
        if (reviewerId <= 0 || reviewerId == applicantId) throw new SecurityException("禁止自审资源申请");
        if (status != Status.PENDING_REVIEW) throw new IllegalStateException("资源申请已审核");
        requireReason(reason);
        Objects.requireNonNull(decision,"decision");
        if (decision == Decision.APPROVE && (quantity <= 0 || quantity > requestedQuantity)
                || decision == Decision.REJECT && quantity != 0) throw new IllegalArgumentException("批准数量不合法");
        return new ResourceRequest(applicantId,requestedQuantity,quantity,0,0,0,
                decision == Decision.APPROVE ? Status.APPROVED : Status.REJECTED,nextVersion());
    }

    public ResourceRequest recordUsage(Usage usage, int quantity, String reason, int expectedVersion) {
        requireVersion(expectedVersion);
        requireApproved();
        requireReason(reason);
        Objects.requireNonNull(usage,"usage");
        if (quantity <= 0) throw new IllegalArgumentException("资源用量必须为正数");
        int used=usedQuantity, returned=returnedQuantity, consumed=consumedQuantity;
        switch (usage) {
            case USE -> {
                if (quantity > approvedQuantity-usedQuantity) throw new IllegalArgumentException("使用量超过剩余批准数量");
                used += quantity;
            }
            case RETURN -> {
                if (quantity > outstandingQuantity()) throw new IllegalArgumentException("归还量超过待结算数量");
                returned += quantity;
            }
            case CONSUME -> {
                if (quantity > outstandingQuantity()) throw new IllegalArgumentException("耗用量超过待结算数量");
                consumed += quantity;
            }
        }
        Status next = used == approvedQuantity && outstandingQuantity(used,returned,consumed) == 0 ? Status.CLOSED : Status.APPROVED;
        return new ResourceRequest(applicantId,requestedQuantity,approvedQuantity,used,returned,consumed,next,nextVersion());
    }

    /** Explicitly release unneeded approval capacity only after all issued resources are settled. */
    public ResourceRequest closeRemaining(String reason, int expectedVersion) {
        requireVersion(expectedVersion);
        requireApproved();
        requireReason(reason);
        if (outstandingQuantity() != 0) throw new IllegalStateException("仍有资源未归还或记录为耗用");
        return new ResourceRequest(applicantId,requestedQuantity,approvedQuantity,usedQuantity,returnedQuantity,consumedQuantity,Status.CLOSED,nextVersion());
    }

    public int outstandingQuantity() { return outstandingQuantity(usedQuantity,returnedQuantity,consumedQuantity); }
    private static int outstandingQuantity(int used, int returned, int consumed) { return used-returned-consumed; }
    private void requireVersion(int expectedVersion) {
        if (version != expectedVersion) throw new IllegalStateException("资源申请已更新，请刷新后重试");
    }
    private void requireApproved() {
        if (status != Status.APPROVED) throw new IllegalStateException("资源申请尚未批准或已结束");
    }
    private static void requireReason(String reason) {
        if (reason == null || reason.isBlank() || reason.length() > 1000) throw new IllegalArgumentException("处理依据不能为空，且不得超过1000字符");
    }
    private int nextVersion() { return Math.incrementExact(version); }
}
