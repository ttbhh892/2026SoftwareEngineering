package com.campus.animal;

import com.campus.animal.animal.api.AreaQuery;
import com.campus.animal.animal.domain.*;
import com.campus.animal.animal.application.*;
import com.campus.animal.support.api.*;
import com.campus.animal.support.infrastructure.TransactionSupport;
import com.fasterxml.jackson.databind.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.*;
import org.springframework.test.util.AopTestUtils;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

@SpringBootTest(properties={
    "spring.datasource.url=${CAMPUS_TEST_DB_URL:jdbc:tc:mysql:8.4:///campus_test}",
    "spring.datasource.username=${CAMPUS_TEST_DB_USER:test}",
    "spring.datasource.password=${CAMPUS_TEST_DB_PASSWORD:test}"})
@AutoConfigureMockMvc
class AnimalIntegrationTests {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    @Autowired AreaQuery areas;
    @Autowired AnimalRepository animals;
    @MockitoSpyBean TransactionSupport transactions;
    private static final String ROOT="/api/v1";
    record Actor(long id,String token) {}
    @BeforeEach void fixtures() {
        db.update("DELETE FROM animal_clue_decisions");
        db.update("DELETE FROM animal_clues");
        db.update("DELETE FROM animals");
        db.update("DELETE FROM activity_areas");
        db.update("INSERT INTO activity_areas(id,public_name,geofence_ciphertext,privacy_level) VALUES(7000,'校园北区','private-location-canary',2)");
    }
    private TransactionSupport transactionTarget() { return AopTestUtils.getUltimateTargetObject(transactions); }
    @AfterEach void clearFault() { reset(transactionTarget()); }
    private MvcResult call(String method,String path,Object body,String token,String key) throws Exception {
        var request=switch(method) {
            case "POST" -> post(ROOT+path);
            default -> get(ROOT+path);
        };
        if (token!=null) request.header("Authorization","Bearer "+token);
        if (key!=null) request.header("Idempotency-Key",key);
        request.header("X-Request-Id","animal-test");
        request.with(r->{r.setRemoteAddr("isolated-"+UUID.randomUUID());return r;});
        if (body!=null) request.contentType("application/json").content(json.writeValueAsBytes(body));
        return mvc.perform(request).andReturn();
    }
    private JsonNode response(MvcResult r,int status) throws Exception {
        assertThat(r.getResponse().getStatus()).as(r.getResponse().getContentAsString()).isEqualTo(status);
        JsonNode node=json.readTree(r.getResponse().getContentAsByteArray());
        if (status>=400) {
            assertThat(node.path("code").asText()).isNotBlank();
            assertThat(node.path("requestId").asText()).isEqualTo("animal-test");
        }
        return node;
    }
    private Actor actor(String role) throws Exception {
        var name="a"+UUID.randomUUID().toString().replace("-","");
        var credentials=Map.of("username",name,"password","animal-test-password","nickname","测试用户");
        long id=response(call("POST","/auth/register",credentials,null,null),201).path("id").asLong();
        if (!role.equals("USER")) db.update("INSERT INTO user_roles(user_id,role_id) SELECT ?,id FROM roles WHERE code=?",id,role);
        String token=response(call("POST","/auth/login",credentials,null,null),200).path("accessToken").asText();
        return new Actor(id,token);
    }
    private Map<String,Object> body() {
        return Map.of("areaId",7000,"appearance","白色短毛","foundAt","2026-01-01T01:02:03.123Z","mediaIds",List.of());
    }
    private long clue(Actor actor) throws Exception {
        long id=response(call("POST","/animal-clues",body(),actor.token(),UUID.randomUUID().toString()),201).path("id").asLong();
        assertThat(id).isBetween(1L, (1L << 53) - 1);
        return id;
    }
    private JsonNode review(long id,Actor actor,String decision,Long target,int version) throws Exception {
        Map<String,Object> cmd=new HashMap<>(Map.of("decision",decision,"note","现场核实依据","version",version));
        if (target!=null) cmd.put("targetAnimalId",target);
        return response(call("POST","/animal-clues/"+id+"/review",cmd,actor.token(),null),200);
    }
    private Map<String,Object> approval(int version) {
        return Map.of("decision","APPROVE_CREATE_ANIMAL","species","CAT","displayName","测试猫","version",version);
    }
    private void animal(long id,AnimalStatus status) {
        Instant at=Instant.parse("2026-01-01T01:02:03.123Z");
        animals.insert(new Animal(id,7000,"动物"+id,Species.CAT,"白猫",status,0,at,at));
    }
    @Test void publicQueriesUseAllowListAndConsistentPagination() throws Exception {
        assertThat(response(call("GET","/animals",null,null,null),200).path("items")).isEmpty();
        long id=1; for(var state:AnimalStatus.values()) animal(id++,state);
        var list=response(call("GET","/animals?size=2&sort=createdAt,asc",null,null,null),200);
        assertThat(list.path("total").asInt()).isEqualTo(7);
        assertThat(list.path("items").get(0).path("id").asLong()).isEqualTo(1);
        assertThat(list.path("items").get(1).path("id").asLong()).isEqualTo(2);
        assertThat(response(call("GET","/animals?page=3&size=2&sort=createdAt,asc",null,null,null),200).path("items").size()).isEqualTo(1);
        assertThat(response(call("GET","/animals?page=99",null,null,null),200).path("items")).isEmpty();
        var item=response(call("GET","/animals/1",null,null,null),200);
        List<String> keys=new ArrayList<>();item.fieldNames().forEachRemaining(keys::add);
        assertThat(keys).containsExactlyInAnyOrder("id","displayName","species","appearance","areaName","status");
        assertThat(item.toString()).doesNotContain("private-location-canary","areaId","reporterId","reviewerId","geofence");
        for(String state:List.of("ARCHIVED","DECEASED")) {
            var filtered=response(call("GET","/animals?status="+state,null,null,null),200);
            assertThat(filtered.path("total").asLong()).isZero();assertThat(filtered.path("items")).isEmpty();
        }
        response(call("GET","/animals/8",null,null,null),404);
        response(call("GET","/animals/9",null,null,null),404);
        response(call("GET","/animals/99999",null,null,null),404);
        var admin=actor("ADMIN");response(call("GET","/animals/9",null,admin.token(),null),404);
        assertThat(response(call("GET","/animals?status=NORMAL",null,null,null),200).path("total").asInt()).isEqualTo(1);
        assertThat(json.writeValueAsString(areas.listPublic())).doesNotContain("privacy","ciphertext","canary");
        assertThat(areas.getPublic(999)).isEmpty();
    }
    @Test void publicInputValidationAndBoundarySizes() throws Exception {
        for(String query:List.of("page=-1","size=0","size=101","sort=id,desc","sort=createdAt,desc;DROP TABLE animals","status=UNKNOWN","page=abc"))
            response(call("GET","/animals?"+query,null,null,null),400);
        response(call("GET","/animals?size=1",null,null,null),200);
        response(call("GET","/animals?size=100&page=2147483647",null,null,null),200);
        response(call("GET","/animals/not-a-number",null,null,null),400);
    }
    @Test void mysqlMappingConstraintsAndVersionCompareAndSet() {
        animal(10,AnimalStatus.NORMAL);
        var before=animals.findById(10).orElseThrow();
        assertThat(before.createdAt()).isEqualTo(Instant.parse("2026-01-01T01:02:03.123Z"));
        var changed=before.transitionTo(AnimalStatus.RESCUING,before.createdAt().plusSeconds(2));
        assertThat(animals.update(changed,0)).isTrue();
        assertThat(animals.update(before,0)).isFalse();
        assertThat(animals.findById(10).orElseThrow().status()).isEqualTo(AnimalStatus.RESCUING);
        assertThatThrownBy(()->db.update("INSERT INTO animals(id,area_id,species,appearance,status,created_at,updated_at) VALUES(11,99999,'CAT','x','NORMAL',NOW(3),NOW(3))"))
            .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }
    @Test void idempotencyPrivacyAndMissingMediaRollback() throws Exception {
        Actor user=actor("USER"),other=actor("USER");
        String key=UUID.randomUUID().toString();
        long id=response(call("POST","/animal-clues",body(),user.token(),key),201).path("id").asLong();
        assertThat(response(call("POST","/animal-clues",body(),user.token(),key),201).path("id").asLong()).isEqualTo(id);
        Map<String,Object> changed=new HashMap<>(body());changed.put("appearance","不同描述");
        response(call("POST","/animal-clues",changed,user.token(),key),409);
        assertThat(response(call("GET","/animal-clues",null,user.token(),null),200).path("total").asInt()).isEqualTo(1);
        assertThat(response(call("GET","/animal-clues",null,other.token(),null),200).path("total").asInt()).isZero();
        response(call("GET","/animal-clues/"+id,null,other.token(),null),404);
        response(call("GET","/animal-clues?view=VERIFICATION",null,user.token(),null),403);
        response(call("POST","/animal-clues/"+id+"/review",Map.of("decision","REJECT","note","错误","version",0),user.token(),null),403);
        changed=new HashMap<>(body());changed.put("mediaIds",List.of(123));
        String mediaKey=UUID.randomUUID().toString();
        assertThat(response(call("POST","/animal-clues",changed,user.token(),mediaKey),403).path("code").asText()).isEqualTo("MEDIA_FORBIDDEN");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM animal_clues",Integer.class)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM idempotency_records WHERE idempotency_key=?",Integer.class,mediaKey)).isZero();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE target_type='ANIMAL_CLUE' AND target_id=?",Integer.class,id)).isEqualTo(1);
    }
    @Test void allReviewDecisionsAndQueueAuthorization() throws Exception {
        Actor user=actor("USER"),volunteer=actor("VOLUNTEER"),admin=actor("ADMIN");animal(10,AnimalStatus.NORMAL);
        for(var decision:ReviewDecision.values()) {
            long id=clue(user);
            review(id,volunteer,decision.name(),decision==ReviewDecision.RECOMMEND_LINK_ANIMAL?10L:null,0);
            response(call("POST","/animal-clues/"+id+"/review",Map.of("decision","REJECT","note","错误","version",0),volunteer.token(),null),409);
        }
        assertThat(db.queryForObject("SELECT COUNT(*) FROM animals",Integer.class)).isEqualTo(1);
        assertThat(response(call("GET","/animal-clues",null,volunteer.token(),null),200).path("total").asLong()).isZero();
        response(call("GET","/animal-clues?view=PENDING_APPROVAL",null,volunteer.token(),null),403);
        assertThat(response(call("GET","/animal-clues?view=PENDING_APPROVAL",null,admin.token(),null),200).path("total").asLong()).isEqualTo(2);
        assertThat(response(call("GET","/animal-clues?view=PENDING_APPROVAL&status=REJECTED",null,admin.token(),null),200).path("total").asLong()).isZero();
    }
    @Test void approvalPublishesOnlyAfterSuccessAndChecksSpecies() throws Exception {
        Actor user=actor("USER"),volunteer=actor("VOLUNTEER"),admin=actor("ADMIN");long id=clue(user);
        review(id,volunteer,"RECOMMEND_CREATE_ANIMAL",null,0);
        assertThat(response(call("GET","/animals",null,null,null),200).path("total").asLong()).isZero();
        String path="/admin/animal-clues/"+id+"/approve";
        response(call("POST",path,approval(1),volunteer.token(),null),403);
        response(call("POST",path,Map.of("decision","APPROVE_CREATE_ANIMAL","version",1),admin.token(),null),422);
        response(call("POST",path,approval(1),admin.token(),null),200);
        response(call("POST",path,approval(1),admin.token(),null),409);
        var detail=response(call("GET","/animal-clues/"+id,null,user.token(),null),200);
        assertThat(detail.path("status").asText()).isEqualTo("CREATED_ANIMAL");
        assertThat(response(call("GET","/animals/"+detail.path("animalId").asLong(),null,null,null),200).path("species").asText()).isEqualTo("CAT");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM animal_clue_decisions WHERE clue_id=?",Integer.class,id)).isEqualTo(2);
        String history="/animal-clues/"+id+"/history";
        var timeline=response(call("GET",history+"?page=0&size=2",null,admin.token(),null),200);
        assertThat(timeline.path("total").asInt()).isEqualTo(3);
        assertThat(timeline.path("items").get(0).path("action").asText()).isEqualTo("SUBMIT");
        assertThat(timeline.path("items").get(1).path("action").asText()).isEqualTo("RECOMMEND_CREATE_ANIMAL");
        assertThat(response(call("GET",history+"?page=1&size=2",null,admin.token(),null),200)
                .path("items").get(0).path("action").asText()).isEqualTo("APPROVE_CREATE_ANIMAL");
        response(call("GET",history,null,actor("USER").token(),null),404);
    }
    @Test void approvalRejectsSubstitutedBindingEvenWhenAttachmentCountMatches() throws Exception {
        Actor user=actor("USER"), volunteer=actor("VOLUNTEER"), admin=actor("ADMIN");
        var random=new java.security.SecureRandom();
        long expected=random.nextLong(1,1L<<53), wrong=random.nextLong(1,1L<<53);
        for(long mediaId:List.of(expected,wrong)) db.update("INSERT INTO media_files(id,owner_id,purpose,object_key,mime_type,size_bytes,status) VALUES(?,?,'ANIMAL_CLUE',?,'image/png',20,'READY')",mediaId,user.id(),"approval-fixture-"+mediaId);
        try {
            var payload=new HashMap<>(body()); payload.put("mediaIds",List.of(expected));
            long id=response(call("POST","/animal-clues",payload,user.token(),UUID.randomUUID().toString()),201).path("id").asLong();
            review(id,volunteer,"RECOMMEND_CREATE_ANIMAL",null,0);
            db.update("DELETE FROM media_bindings WHERE media_id=?",expected);
            db.update("INSERT INTO media_bindings(media_id,target_type,target_id) VALUES(?,'ANIMAL_CLUE',?)",wrong,id);
            String path="/admin/animal-clues/"+id+"/approve";
            assertThat(response(call("POST",path,approval(1),admin.token(),null),422).path("code").asText()).isEqualTo("MEDIA_NOT_READY");
            assertThat(db.queryForObject("SELECT status FROM animal_clues WHERE id=?",String.class,id)).isEqualTo("PENDING_APPROVAL");
            assertThat(db.queryForObject("SELECT COUNT(*) FROM animals",Integer.class)).isZero();
            assertThat(db.queryForObject("SELECT COUNT(*) FROM animal_clue_decisions WHERE clue_id=?",Integer.class,id)).isEqualTo(1);
            assertThat(db.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE target_id=? AND action='APPROVE_CREATE_ANIMAL'",Integer.class,id)).isZero();
            db.update("DELETE FROM media_bindings WHERE media_id=?",wrong);
            db.update("INSERT INTO media_bindings(media_id,target_type,target_id) VALUES(?,'ANIMAL_CLUE',?)",expected,id);
            response(call("POST",path,approval(1),admin.token(),null),200);
            assertThat(db.queryForObject("SELECT COUNT(*) FROM animals",Integer.class)).isEqualTo(1);
        } finally {
            db.update("DELETE FROM media_bindings WHERE media_id IN (?,?)",expected,wrong);
            db.update("DELETE FROM media_files WHERE id IN (?,?)",expected,wrong);
        }
    }
    @Test void linkingRechecksTargetAndReturnedClueKeepsReviewer() throws Exception {
        Actor user=actor("USER"),v=actor("VOLUNTEER"),other=actor("VOLUNTEER"),admin=actor("ADMIN");animal(10,AnimalStatus.NORMAL);animal(11,AnimalStatus.NORMAL);
        long id=clue(user);review(id,v,"RECOMMEND_LINK_ANIMAL",10L,0);
        String path="/admin/animal-clues/"+id+"/approve";
        response(call("POST",path,Map.of("decision","APPROVE_LINK_ANIMAL","targetAnimalId",11,"version",1),admin.token(),null),409);
        db.update("UPDATE animals SET status='ARCHIVED',version=version+1 WHERE id=10");
        response(call("POST",path,Map.of("decision","APPROVE_LINK_ANIMAL","targetAnimalId",10,"version",1),admin.token(),null),422);
        response(call("POST",path,Map.of("decision","RETURN_FOR_REVIEW","reason","重新确认目标","version",1),admin.token(),null),200);
        response(call("POST","/animal-clues/"+id+"/review",Map.of("decision","RECOMMEND_CREATE_ANIMAL","version",2),other.token(),null),409);
        review(id,v,"RECOMMEND_LINK_ANIMAL",11L,2);
        response(call("POST",path,Map.of("decision","APPROVE_LINK_ANIMAL","targetAnimalId",11,"version",3),admin.token(),null),200);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM animals",Integer.class)).isEqualTo(2);
    }
    @Test void concurrentApprovalsCreateExactlyOneAnimal() throws Exception {
        Actor user=actor("USER"),v=actor("VOLUNTEER"),admin=actor("ADMIN");long id=clue(user);
        review(id,v,"RECOMMEND_CREATE_ANIMAL",null,0);
        var pool=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);
        try {
            Callable<Integer> action=()->{start.await();return call("POST","/admin/animal-clues/"+id+"/approve",approval(1),admin.token(),null).getResponse().getStatus();};
            var first=pool.submit(action);var second=pool.submit(action);start.countDown();
            assertThat(List.of(first.get(20,TimeUnit.SECONDS),second.get(20,TimeUnit.SECONDS))).containsExactlyInAnyOrder(200,409);
        } finally { pool.shutdownNow(); }
        assertThat(db.queryForObject("SELECT COUNT(*) FROM animals",Integer.class)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM notification_outbox WHERE event_type='animal.clue-approved.v1' AND JSON_EXTRACT(payload,'$.clueId')=?",Integer.class,id)).isEqualTo(1);
    }
    @Test void outboxFailureRollsBackAnimalClueHistoryAndAudit() throws Exception {
        Actor user=actor("USER"),v=actor("VOLUNTEER"),admin=actor("ADMIN");long id=clue(user);
        review(id,v,"RECOMMEND_CREATE_ANIMAL",null,0);
        doThrow(new IllegalStateException("injected outbox failure")).when(transactionTarget()).append(argThat(e->e.eventType().equals("animal.clue-approved.v1")));
        response(call("POST","/admin/animal-clues/"+id+"/approve",approval(1),admin.token(),null),500);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM animals",Integer.class)).isZero();
        assertThat(db.queryForObject("SELECT status FROM animal_clues WHERE id=?",String.class,id)).isEqualTo("PENDING_APPROVAL");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM animal_clue_decisions WHERE clue_id=?",Integer.class,id)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE target_id=? AND action='APPROVE_CREATE_ANIMAL'",Integer.class,id)).isZero();
        reset(transactionTarget());
        response(call("POST","/admin/animal-clues/"+id+"/approve",approval(1),admin.token(),null),200);
    }
    @Test void simultaneousSameKeySubmissionsReuseOneResult() throws Exception {
        Actor user=actor("USER");String key=UUID.randomUUID().toString();
        var pool=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);
        try {
            Callable<Long> action=()->{start.await();return response(call("POST","/animal-clues",body(),user.token(),key),201).path("id").asLong();};
            var a=pool.submit(action);var b=pool.submit(action);start.countDown();
            assertThat(a.get(20,TimeUnit.SECONDS)).isEqualTo(b.get(20,TimeUnit.SECONDS));
        } finally {pool.shutdownNow();}
        assertThat(db.queryForObject("SELECT COUNT(*) FROM animal_clues",Integer.class)).isEqualTo(1);
    }
}

