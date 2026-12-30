package com.campus.animal.animal;

import com.campus.animal.animal.domain.*;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import static org.assertj.core.api.Assertions.*;

class AnimalDomainTests {
    private final Instant now=Instant.parse("2026-01-01T01:02:03.123Z");
    private AnimalClue clue() { return AnimalClue.submitted(1,10,20,"白色短毛",now,List.of(),now); }
    @ParameterizedTest @EnumSource(ReviewDecision.class)
    void everyReviewDecisionKeepsFormalAnimalUnset(ReviewDecision decision) {
        var next=clue().review(30,false,decision,decision==ReviewDecision.RECOMMEND_LINK_ANIMAL ? 40L : null,"依据",now);
        assertThat(next.animalId()).isNull();
        assertThat(next.version()).isEqualTo(1);
        assertThat(next.reviewerId()).isEqualTo(30);
        assertThat(next.status()).isEqualTo(switch(decision) {
            case REQUEST_MORE_INFO -> ClueStatus.PENDING_SUPPLEMENT;
            case REJECT -> ClueStatus.REJECTED;
            case MARK_EXPIRED -> ClueStatus.EXPIRED;
            default -> ClueStatus.PENDING_APPROVAL;
        });
    }
    @Test void returningPreservesReviewerAndPreventsTakeover() {
        var pending=clue().review(30,false,ReviewDecision.RECOMMEND_CREATE_ANIMAL,null,null,now);
        var returned=pending.approve(ApprovalDecision.RETURN_FOR_REVIEW,null,"补证",now);
        assertThat(returned.status()).isEqualTo(ClueStatus.VERIFYING);
        assertThatThrownBy(()->returned.review(31,false,ReviewDecision.REJECT,null,"拒绝",now))
                .isInstanceOf(DomainViolation.class).extracting("code").isEqualTo("REVIEWER_CONFLICT");
        assertThat(returned.review(30,false,ReviewDecision.REJECT,null,"拒绝",now).status()).isEqualTo(ClueStatus.REJECTED);
    }
    @Test void mismatchedApprovalAndTerminalReviewAreRejected() {
        var link=clue().review(30,false,ReviewDecision.RECOMMEND_LINK_ANIMAL,40L,"依据",now);
        assertThatThrownBy(()->link.approve(ApprovalDecision.APPROVE_CREATE_ANIMAL,41L,null,now)).isInstanceOf(DomainViolation.class);
        assertThatThrownBy(()->link.approve(ApprovalDecision.APPROVE_LINK_ANIMAL,41L,null,now)).isInstanceOf(DomainViolation.class);
        var done=link.approve(ApprovalDecision.APPROVE_LINK_ANIMAL,40L,null,now);
        assertThat(done.animalId()).isEqualTo(40);
        assertThatThrownBy(()->done.review(30,true,ReviewDecision.MARK_EXPIRED,null,"失效",now)).isInstanceOf(DomainViolation.class);
    }
    @Test void fakeRepositoryRejectsStaleWriteWithoutOverwriting() {
        var repo=new FakeClueRepository(); repo.insert(clue());
        var next=clue().review(30,false,ReviewDecision.REJECT,null,"错误",now);
        assertThat(repo.update(next,0)).isTrue();
        assertThat(repo.update(clue(),0)).isFalse();
        assertThat(repo.findById(1)).contains(next);
    }
    @Test void animalLifecycleRejectsSkippingHandoverAndAllowsReturn() {
        var normal=new Animal(1,20,null,Species.CAT,"白猫",AnimalStatus.NORMAL,0,now,now);
        assertThatThrownBy(()->normal.transitionTo(AnimalStatus.ADOPTED,now)).isInstanceOf(DomainViolation.class);
        var adopted=normal.transitionTo(AnimalStatus.ADOPTABLE,now).transitionTo(AnimalStatus.TRIAL,now).transitionTo(AnimalStatus.ADOPTED,now);
        assertThat(adopted.transitionTo(AnimalStatus.ADOPTABLE,now).version()).isEqualTo(4);
        assertThat(AnimalStatus.DECEASED.isPublic()).isFalse();
        assertThat(AnimalStatus.ARCHIVED.isPublic()).isFalse();
    }
}
