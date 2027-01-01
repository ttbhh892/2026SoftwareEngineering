package com.campus.animal;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.campus.animal.animal.application.*;
import com.campus.animal.animal.domain.*;
import com.campus.animal.support.api.*;
import com.campus.animal.support.web.BusinessException;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** A test-only media port verifies transaction participation; this is not #28 integration evidence. */
@SpringBootTest(properties={
    "spring.datasource.url=${CAMPUS_TEST_DB_URL:jdbc:tc:mysql:8.4:///campus_test}",
    "spring.datasource.username=${CAMPUS_TEST_DB_USER:test}",
    "spring.datasource.password=${CAMPUS_TEST_DB_PASSWORD:test}"})
class AnimalMediaIntegrationTests {
    @Autowired AnimalClueApplicationService service;
    @Autowired JdbcTemplate db;
    @MockitoBean MediaBindingPort media;
    long userId,areaId;
    @BeforeEach void seed() {
        userId=IdWorker.getId();areaId=IdWorker.getId();
        db.update("INSERT INTO users(id,username,password_hash,nickname,status) VALUES(?,?,'test-only','测试','ACTIVE')",userId,"media"+userId);
        db.update("INSERT INTO activity_areas(id,public_name) VALUES(?,'测试模糊区域')",areaId);
    }
    private ClueCommands.Create command() {
        return new ClueCommands.Create(areaId,"照片线索",Instant.parse("2026-01-01T00:00:00Z"),List.of(55L));
    }
    private CurrentUser actor() { return new CurrentUser(userId,Set.of("USER")); }
    @Test void ownershipOrUnsafeMediaRejectionRollsBackAllCallerWrites() {
        for(String code:List.of("MEDIA_FORBIDDEN","MEDIA_NOT_READY","MEDIA_BIND_FAILED")) {
            reset(media);
            doThrow(new BusinessException(code,"测试媒体拒绝",HttpStatus.FORBIDDEN)).when(media).validateAndBind(any(),anyList(),anyString(),anyLong());
            String key=UUID.randomUUID().toString();
            assertThatThrownBy(()->service.create(actor(),command(),key,"media-test"))
                .isInstanceOf(BusinessException.class).extracting("code").isEqualTo(code);
            assertThat(db.queryForObject("SELECT COUNT(*) FROM animal_clues WHERE reporter_id=?",Integer.class,userId)).isZero();
            assertThat(db.queryForObject("SELECT COUNT(*) FROM idempotency_records WHERE idempotency_key=?",Integer.class,key)).isZero();
            assertThat(db.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE operator_id=?",Integer.class,userId)).isZero();
        }
    }
    @Test void attachmentBindingAndApprovalRecheckUseThePort() {
        long id=service.create(actor(),command(),UUID.randomUUID().toString(),"media-test").id();
        verify(media).validateAndBind(actor(),List.of(55L),"ANIMAL_CLUE",id);
        var admin=new CurrentUser(userId,Set.of("ADMIN"));
        service.review(admin,id,new ClueCommands.Review(ReviewDecision.RECOMMEND_CREATE_ANIMAL,null,"已核实",0),"media-test");
        doThrow(new BusinessException("MEDIA_NOT_READY","附件失效",HttpStatus.UNPROCESSABLE_ENTITY))
                .when(media).validateBoundReferences(admin,List.of(55L),"ANIMAL_CLUE",id);
        assertThatThrownBy(()->service.approve(admin,id,new ClueCommands.Approve(ApprovalDecision.APPROVE_CREATE_ANIMAL,null,null,1,Species.CAT,null),"media-test"))
                .isInstanceOf(BusinessException.class);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM animals WHERE area_id=?",Integer.class,areaId)).isZero();
        assertThat(db.queryForObject("SELECT status FROM animal_clues WHERE id=?",String.class,id)).isEqualTo("PENDING_APPROVAL");
    }
}
