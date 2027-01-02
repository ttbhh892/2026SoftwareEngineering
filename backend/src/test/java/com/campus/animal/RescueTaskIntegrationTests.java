package com.campus.animal;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

@SpringBootTest(properties={
        "spring.datasource.url=${CAMPUS_TEST_DB_URL:jdbc:tc:mysql:8.4:///campus_test}",
        "spring.datasource.username=${CAMPUS_TEST_DB_USER:test}",
        "spring.datasource.password=${CAMPUS_TEST_DB_PASSWORD:test}",
        "RESCUE_PRIVATE_KEY=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="})
@AutoConfigureMockMvc
class RescueTaskIntegrationTests {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    record Actor(long id, String token) {}
    private final SecureRandom random = new SecureRandom();
    private long area, animal, caseId, sourceClue;
    private Actor owner;

    @BeforeEach void setup() throws Exception {
        area=random.nextLong(1,1L<<53); animal=random.nextLong(1,1L<<53);
        db.update("INSERT INTO activity_areas(id,public_name) VALUES(?,'任务测试区域')",area);
        db.update("INSERT INTO animals(id,area_id,species,appearance,status,created_at,updated_at) VALUES(?,?,'CAT','测试','NORMAL',NOW(3),NOW(3))",animal,area);
        owner=actor("VOLUNTEER","TRANSPORT");
        caseId=call(post("/api/v1/rescue-cases").header("Idempotency-Key",UUID.randomUUID().toString()), owner,
                Map.of("animalId",animal,"urgency","HIGH","summary","测试事件"),201).path("id").asLong();
    }

    @AfterEach void cleanup() {
        db.update("DELETE h FROM rescue_resource_history h JOIN rescue_resource_requests r ON r.id=h.resource_id WHERE r.case_id=?",caseId);
        db.update("DELETE FROM rescue_resource_requests WHERE case_id=?",caseId);
        db.update("DELETE h FROM rescue_task_history h JOIN rescue_tasks t ON t.id=h.task_id WHERE t.case_id=?",caseId);
        db.update("DELETE p FROM task_participants p JOIN rescue_tasks t ON t.id=p.task_id WHERE t.case_id=?",caseId);
        db.update("DELETE FROM rescue_tasks WHERE case_id=?",caseId);
        var assessments=db.queryForList("SELECT assessment_id FROM rescue_cases WHERE id=?",Long.class,caseId);
        db.update("DELETE FROM rescue_cases WHERE id=?",caseId);
        for (long assessment:assessments) db.update("DELETE FROM rescue_assessments WHERE id=?",assessment);
        if (sourceClue > 0) db.update("DELETE FROM rescue_clues WHERE id=?",sourceClue);
        db.update("DELETE FROM animals WHERE id=?",animal);
        db.update("DELETE FROM activity_areas WHERE id=?",area);
    }

    @Test void qualificationOwnershipMembershipHistoryAndVersionAreEnforced() throws Exception {
        Actor first=actor("VOLUNTEER","TRANSPORT"), second=actor("VOLUNTEER","TRANSPORT"), wrong=actor("VOLUNTEER","FOSTER"), ordinary=actor("USER",null);
        call(post(caseTasks()),ordinary,createBody(),403);
        call(post(caseTasks()),first,createBody(),403);
        var past=new HashMap<>(createBody()); past.put("deadline",Instant.now().minusSeconds(60).toString());
        call(post(caseTasks()),owner,past,422);
        var invalid=new HashMap<>(createBody()); invalid.put("leaderId",wrong.id());
        call(post(caseTasks()),owner,invalid,422);
        long id=call(post(caseTasks()),owner,createBody(),201).path("id").asLong();
        assertThat(call(get(task(id)),owner,null,200).path("status").asText()).isEqualTo("WAITING");
        call(get(task(id)),ordinary,null,403);
        assertThat(call(get(task(id)),wrong,null,200).has("goal")).isFalse();
        call(post(task(id)+"/join"),wrong,null,422);
        assertThat(call(post(task(id)+"/join"),first,null,200).path("version").asInt()).isEqualTo(1);
        assertThat(call(post(task(id)+"/join"),first,null,200).path("version").asInt()).isEqualTo(1);
        assertThat(call(post(task(id)+"/join"),second,null,200).path("version").asInt()).isEqualTo(2);
        assertThat(call(get(task(id)),owner,null,200).path("leaderId").asLong()).isEqualTo(first.id());
        assertThat(call(get(task(id)),first,null,200).path("participants").size()).isEqualTo(1);
        call(post(task(id)+"/leave"),first,Map.of("reason","退出","version",1),409);
        call(post(task(id)+"/leave"),first,Map.of("reason","退出","version",2),200);
        assertThat(call(get(task(id)),owner,null,200).path("leaderId").asLong()).isEqualTo(second.id());
        assertThat(call(post(task(id)+"/leave"),second,Map.of("reason","退出","version",3),200).path("status").asText()).isEqualTo("WAITING");
        var detail=call(get(task(id)),owner,null,200);
        assertThat(detail.path("leaderId").isNull()).isTrue();
        assertThat(detail.path("participants").size()).isEqualTo(2);
        assertThat(detail.path("history").size()).isEqualTo(5);
        assertThat(detail.path("participantCount").asInt()).isZero();
        assertThat(call(post(task(id)+"/join"),first,null,200).path("version").asInt()).isEqualTo(5);
        assertThat(call(get(task(id)),owner,null,200).path("participants").size()).isEqualTo(3);
        assertThat(call(get(caseTasks()+"?size=1"),owner,null,200).path("total").asInt()).isEqualTo(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE target_type='RESCUE_TASK' AND target_id=?",Integer.class,id)).isEqualTo(6);
    }

    @Test void concurrentJoinCreatesOneLeaderAndNoDuplicateMembership() throws Exception {
        Actor first=actor("VOLUNTEER","TRANSPORT"), second=actor("VOLUNTEER","TRANSPORT");
        long id=call(post(caseTasks()),owner,createBody(),201).path("id").asLong();
        var pool=Executors.newFixedThreadPool(2);
        var start=new CountDownLatch(1);
        try {
            Callable<JsonNode> joinFirst=()->{start.await(); return call(post(task(id)+"/join"),first,null,200);};
            Callable<JsonNode> joinSecond=()->{start.await(); return call(post(task(id)+"/join"),second,null,200);};
            var a=pool.submit(joinFirst); var b=pool.submit(joinSecond); start.countDown();
            assertThat(List.of(a.get(15,TimeUnit.SECONDS).path("version").asInt(),b.get(15,TimeUnit.SECONDS).path("version").asInt())).containsExactlyInAnyOrder(1,2);
        } finally { pool.shutdownNow(); }
        var detail=call(get(task(id)),owner,null,200);
        assertThat(detail.path("leaderId").asLong()).isIn(first.id(),second.id());
        assertThat(detail.path("participantCount").asInt()).isEqualTo(2);
        long leader=detail.path("leaderId").asLong();
        Actor nonLeader=leader==first.id()?second:first;
        Actor currentLeader=leader==first.id()?first:second;
        Actor admin=actor("ADMIN",null), wrong=actor("VOLUNTEER","FOSTER");
        call(post(task(id)+"/start"),nonLeader,Map.of("reason","开始","version",2),403);
        call(post(task(id)+"/start"),currentLeader,Map.of("reason","开始","version",2),200);
        call(post(task(id)+"/leave"),nonLeader,Map.of("reason","退出","version",3),200);
        assertThat(call(post(task(id)+"/leave"),currentLeader,Map.of("reason","退出","version",4),200).path("status").asText()).isEqualTo("PAUSED");
        call(post(task(id)+"/join"),first,null,409);
        assertThat(call(get(caseTasks()+"?mine=true&status=PAUSED"),first,null,200).path("total").asInt()).isEqualTo(1);
        assertThat(call(get(caseTasks()+"?mine=true&status=PAUSED"),wrong,null,200).path("total").asInt()).isZero();
        var former=call(get(task(id)),first,null,200);
        assertThat(former.path("participants").get(0).path("leftAt").isTextual()).isTrue();
        assertThat(former.has("goal")).isFalse();
        call(post(task(id)+"/resume"),admin,Map.of("reason","尝试恢复","version",5),409);
        var assignment=Map.of("volunteerId",first.id(),"reason","协调接手","version",5);
        call(post(task(id)+"/assign"),owner,assignment,403);
        call(post(task(id)+"/assign"),admin,Map.of("volunteerId",wrong.id(),"reason","能力错误","version",5),422);
        assertThat(call(post(task(id)+"/assign"),admin,assignment,200).path("status").asText()).isEqualTo("PAUSED");
        call(post(task(id)+"/assign"),admin,assignment,409);
        assertThat(call(get(task(id)),first,null,200).path("participants").size()).isEqualTo(2);
        assertThat(call(post(task(id)+"/resume"),admin,Map.of("reason","条件满足","version",6),200).path("status").asText()).isEqualTo("IN_PROGRESS");
        call(post(task(id)+"/pause"),second,Map.of("reason","暂无权限","version",7),403);
        call(post(task(id)+"/pause"),first,Map.of("reason","等待外援","version",7),200);
        String cancel="/api/v1/admin/rescue-tasks/"+id+"/cancel";
        call(post(cancel),owner,Map.of("reason","不可执行","version",8),403);
        call(post(cancel),admin,Map.of("reason","不可执行","version",8),200);
        call(post(task(id)+"/join"),second,null,409);
        call(post(task(id)+"/leave"),first,Map.of("reason","结束","version",9),409);
        assertThat(call(get(task(id)),admin,null,200).path("history").size()).isEqualTo(10);
        db.update("UPDATE rescue_tasks SET status='COMPLETED' WHERE id=?",id);
        call(post(task(id)+"/join"),second,null,409);
        call(post(task(id)+"/leave"),first,Map.of("reason","完成","version",9),409);
        db.update("UPDATE rescue_cases SET status='CANCELLED' WHERE id=?",caseId);
        call(post(caseTasks()),owner,createBody(),409);
    }

    @Test void taskScopedLocationIsVisibleOnlyToCurrentQualifiedParticipants() throws Exception {
        Actor volunteer=actor("VOLUNTEER","TRANSPORT");
        Actor unrelated=actor("VOLUNTEER","TRANSPORT");
        sourceClue=call(post("/api/v1/rescue-clues").header("Idempotency-Key",UUID.randomUUID().toString()),owner,
                Map.of("areaId",area,"summary","带私密信息的线索","preciseLocation","private-location",
                        "contact","private-contact","mediaIds",List.of()),201).path("id").asLong();
        db.update("UPDATE rescue_cases SET clue_id=? WHERE id=?",sourceClue,caseId);
        var shared=new HashMap<>(createBody());
        shared.put("privateScope","ACTIVE_PARTICIPANTS");
        long restricted=call(post(caseTasks()),owner,createBody(),201).path("id").asLong();
        long sharedId=call(post(caseTasks()),owner,shared,201).path("id").asLong();
        call(post(task(restricted)+"/join"),volunteer,null,200);
        assertThat(call(get(task(restricted)),volunteer,null,200).has("privateDetails")).isFalse();
        assertThat(call(get(task(sharedId)),unrelated,null,200).has("privateDetails")).isFalse();
        call(post(task(sharedId)+"/join"),volunteer,null,200);
        assertThat(call(get(task(sharedId)),volunteer,null,200).path("privateDetails").path("contact").asText())
                .isEqualTo("private-contact");
        assertThat(call(get(caseTasks()),volunteer,null,200).toString()).doesNotContain("private-contact","private-location");
        call(post(task(sharedId)+"/leave"),volunteer,Map.of("reason","退出","version",1),200);
        assertThat(call(get(task(sharedId)),volunteer,null,200).has("privateDetails")).isFalse();
    }

    @Test void rescueResourceRequestPersistsApprovalUsageAndSettlement() throws Exception {
        Actor outsider=actor("VOLUNTEER","TRANSPORT"), admin=actor("ADMIN",null);
        String collection="/api/v1/rescue-cases/"+caseId+"/resources";
        var input=Map.of("category","CAGE","quantity",3,"purpose","周转笼具");
        String key=UUID.randomUUID().toString();
        call(post(collection).header("Idempotency-Key",key),outsider,input,403);
        long id=call(post(collection).header("Idempotency-Key",key),owner,input,201).path("id").asLong();
        assertThat(call(post(collection).header("Idempotency-Key",key),owner,input,201).path("id").asLong()).isEqualTo(id);
        call(post(collection).header("Idempotency-Key",key),owner,Map.of("category","CAGE","quantity",4,"purpose","变更"),409);
        String resource="/api/v1/rescue-resources/"+id;
        call(get(resource),outsider,null,404);
        assertThat(call(get(collection),outsider,null,200).path("total").asInt()).isZero();
        long own=call(post(collection).header("Idempotency-Key",UUID.randomUUID().toString()),admin,input,201).path("id").asLong();
        var review=Map.of("decision","APPROVE","quantity",2,"reason","核准两件","version",0);
        call(post("/api/v1/rescue-resources/"+own+"/review"),admin,review,403);
        call(post(resource+"/review"),owner,review,403);
        call(post(resource+"/review"),admin,Map.of("decision","APPROVE","quantity",4,"reason","超量","version",0),422);
        call(post(resource+"/review"),admin,review,200);
        call(post(resource+"/review"),admin,review,409);
        call(post(resource+"/usage"),outsider,Map.of("action","USE","quantity",1,"reason","无权限","version",1),403);
        call(post(resource+"/usage"),owner,Map.of("action","USE","quantity",2,"reason","领用","version",1),200);
        call(post(resource+"/usage"),owner,Map.of("action","RETURN","quantity",3,"reason","超量","version",2),422);
        db.update("UPDATE rescue_cases SET status='RESOLVED' WHERE id=?",caseId);
        call(post(collection).header("Idempotency-Key",UUID.randomUUID().toString()),owner,input,409);
        call(post(resource+"/usage"),owner,Map.of("action","USE","quantity",1,"reason","已结案","version",2),409);
        call(post(resource+"/usage"),owner,Map.of("action","RETURN","quantity",1,"reason","归还一件","version",2),200);
        call(post(resource+"/usage"),owner,Map.of("action","CONSUME","quantity",1,"reason","耗用记录","version",3),200);
        var detail=call(get(resource),admin,null,200);
        assertThat(detail.path("status").asText()).isEqualTo("CLOSED");
        assertThat(detail.path("history").size()).isEqualTo(5);
        assertThat(detail.path("outstandingQuantity").asInt()).isZero();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE target_type='RESCUE_RESOURCE' AND target_id=?",Integer.class,id)).isEqualTo(5);
        assertThat(db.queryForObject("""
                SELECT COUNT(*) FROM notification_outbox WHERE event_type LIKE 'rescue.resource.%'
                AND JSON_EXTRACT(payload,'$.resourceId')=?
                """,Integer.class,id)).isEqualTo(5);
    }

    private String caseTasks() { return "/api/v1/rescue-cases/"+caseId+"/tasks"; }
    private String task(long id) { return "/api/v1/rescue-tasks/"+id; }
    private Map<String,Object> createBody() { return Map.of("taskType","TRANSPORT","requiredCapability","TRANSPORT","deadline",Instant.now().plus(1,ChronoUnit.DAYS).toString(),"goal","private-task-goal"); }
    private Actor actor(String role,String capability) throws Exception {
        var body=Map.of("username","t"+UUID.randomUUID().toString().replace("-",""),"password","rescue-task-test-123","nickname","task-test");
        long id=call(post("/api/v1/auth/register"),null,body,201).path("id").asLong();
        if (!role.equals("USER")) db.update("INSERT INTO user_roles(user_id,role_id) SELECT ?,id FROM roles WHERE code=?",id,role);
        if (capability!=null) db.update("INSERT INTO volunteer_capabilities(user_id,capability) VALUES(?,?)",id,capability);
        return new Actor(id,call(post("/api/v1/auth/login"),null,body,200).path("accessToken").asText());
    }
    private JsonNode call(MockHttpServletRequestBuilder request,Actor actor,Object body,int expected) throws Exception {
        if (actor!=null) request.header("Authorization","Bearer "+actor.token());
        if (body!=null) request.contentType("application/json").content(json.writeValueAsBytes(body));
        request.header("X-Request-Id","task40-"+UUID.randomUUID()).with(r->{r.setRemoteAddr(UUID.randomUUID().toString());return r;});
        var response=mvc.perform(request).andReturn().getResponse();
        assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(expected);
        return json.readTree(response.getContentAsByteArray());
    }
}
