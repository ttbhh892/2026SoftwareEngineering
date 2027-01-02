package com.campus.animal.rescue;

import com.campus.animal.rescue.domain.ResourceRequest;
import org.junit.jupiter.api.Test;
import static com.campus.animal.rescue.domain.ResourceRequest.Decision.*;
import static com.campus.animal.rescue.domain.ResourceRequest.Status.*;
import static com.campus.animal.rescue.domain.ResourceRequest.Usage.*;
import static org.assertj.core.api.Assertions.*;

class ResourceRequestDomainTests {
    @Test void reviewRequiresIndependentReviewerValidQuantityAndVersion() {
        var pending=ResourceRequest.submit(101,5);
        assertThat(pending.status()).isEqualTo(PENDING_REVIEW);
        assertThatThrownBy(()->pending.review(101,APPROVE,5,"同意",0)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(()->pending.review(102,APPROVE,6,"同意",0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->pending.review(102,APPROVE,5,"",0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->pending.review(102,APPROVE,5,"同意",1)).isInstanceOf(IllegalStateException.class);
        var approved=pending.review(102,APPROVE,3,"部分批准",0);
        assertThat(approved.status()).isEqualTo(APPROVED);
        assertThat(approved.approvedQuantity()).isEqualTo(3);
        assertThat(approved.version()).isOne();
        assertThatThrownBy(()->approved.review(102,REJECT,0,"拒绝",1)).isInstanceOf(IllegalStateException.class);
    }

    @Test void rejectedOrUnreviewedRequestCannotIssueResources() {
        var pending=ResourceRequest.submit(101,2);
        assertThatThrownBy(()->pending.recordUsage(USE,1,"领用",0)).isInstanceOf(IllegalStateException.class);
        var rejected=pending.review(102,REJECT,0,"没有资源",0);
        assertThat(rejected.status()).isEqualTo(REJECTED);
        assertThatThrownBy(()->rejected.recordUsage(USE,1,"领用",1)).isInstanceOf(IllegalStateException.class);
    }

    @Test void useReturnAndConsumptionNeverExceedApprovedOrOutstandingQuantity() {
        var approved=ResourceRequest.submit(101,4).review(102,APPROVE,4,"同意",0);
        assertThatThrownBy(()->approved.recordUsage(USE,5,"领取",1)).isInstanceOf(IllegalArgumentException.class);
        var used=approved.recordUsage(USE,4,"领取",1);
        assertThat(used.outstandingQuantity()).isEqualTo(4);
        assertThatThrownBy(()->used.recordUsage(RETURN,5,"归还",2)).isInstanceOf(IllegalArgumentException.class);
        var returned=used.recordUsage(RETURN,2,"归还",2);
        assertThat(returned.outstandingQuantity()).isEqualTo(2);
        var closed=returned.recordUsage(CONSUME,2,"耗用",3);
        assertThat(closed.status()).isEqualTo(CLOSED);
        assertThat(closed.outstandingQuantity()).isZero();
        assertThat(closed.version()).isEqualTo(4);
        assertThatThrownBy(()->closed.recordUsage(USE,1,"领取",4)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(()->returned.recordUsage(CONSUME,1,"耗用",2)).isInstanceOf(IllegalStateException.class);
    }

    @Test void unusedCapacityCanCloseOnlyWhenAllIssuedResourcesAreSettled() {
        var approved=ResourceRequest.submit(101,5).review(102,APPROVE,5,"同意",0);
        var used=approved.recordUsage(USE,3,"领取",1);
        assertThatThrownBy(()->used.closeRemaining("无需其余资源",2)).isInstanceOf(IllegalStateException.class);
        var returned=used.recordUsage(RETURN,3,"归还",2);
        var closed=returned.closeRemaining("无需其余资源",3);
        assertThat(closed.status()).isEqualTo(CLOSED);
        assertThat(closed.approvedQuantity()).isEqualTo(5);
        assertThat(closed.usedQuantity()).isEqualTo(3);
    }
}
