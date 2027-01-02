package com.campus.animal;

import com.campus.animal.community.api.CommunityReferencePort;
import com.campus.animal.support.api.CurrentUser;
import com.campus.animal.support.web.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.security.SecureRandom;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.GenericContainer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/** Real animal and community adapters, DB and Redis; no reference/authorization doubles. */
@SpringBootTest(properties = {
    "spring.datasource.url=${CAMPUS_TEST_DB_URL:jdbc:tc:mysql:8.4:///campus_test}",
    "spring.datasource.username=${CAMPUS_TEST_DB_USER:test}",
    "spring.datasource.password=${CAMPUS_TEST_DB_PASSWORD:test}"})
@AutoConfigureMockMvc
class AnimalCommunityReferenceIntegrationTests {
    private static GenericContainer<?> redis;
    @DynamicPropertySource static void redisProperties(DynamicPropertyRegistry registry) {
        String host = System.getenv("CAMPUS_TEST_REDIS_HOST");
        if (host == null || host.isBlank()) {
            redis = new GenericContainer<>("redis:8.4-alpine").withExposedPorts(6379);
            redis.start();
            registry.add("spring.data.redis.host", redis::getHost);
            registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
        } else {
            registry.add("spring.data.redis.host", () -> host);
            registry.add("spring.data.redis.port", () -> System.getenv().getOrDefault("CAMPUS_TEST_REDIS_PORT", "6379"));
        }
        registry.add("spring.data.redis.password", () -> System.getenv().getOrDefault("CAMPUS_TEST_REDIS_PASSWORD", ""));
    }
    @AfterAll static void stopRedis() { if (redis != null) redis.stop(); }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    @Autowired List<CommunityReferencePort> ports;
    private final SecureRandom random = new SecureRandom();
    private final List<Long> users = new ArrayList<>();
    private long area, first, second, archived, deceased, unnamed;
    private String prefix;
    record Actor(long id, String token) {}

    @BeforeEach void seed() {
        prefix = "ref76-" + UUID.randomUUID();
        area = id();
        db.update("INSERT INTO activity_areas(id,public_name,geofence_ciphertext) VALUES(?,?,?)",area,"public-area-canary","private-location-canary");
        first = animal(prefix + "-a", "NORMAL");
        second = animal(prefix + "-b", "RESCUING");
        archived = animal(prefix + "-archived", "ARCHIVED");
        deceased = animal(prefix + "-deceased", "DECEASED");
        unnamed = animal(null, "MISSING");
    }
    @AfterEach void cleanup() {
        for (long user : users) {
            db.update("DELETE h FROM community_post_history h JOIN community_posts p ON p.id=h.post_id WHERE p.author_id=?", user);
            db.update("DELETE FROM community_posts WHERE author_id=?", user);
            db.update("DELETE FROM animal_follows WHERE user_id=?", user);
        }
        var assessments = db.queryForList("SELECT assessment_id FROM rescue_cases WHERE animal_id IN (SELECT id FROM animals WHERE area_id=?)",Long.class,area);
        db.update("DELETE FROM rescue_cases WHERE animal_id IN (SELECT id FROM animals WHERE area_id=?)",area);
        for (long assessment : assessments) db.update("DELETE FROM rescue_assessments WHERE id=?",assessment);
        db.update("DELETE FROM animals WHERE area_id=?", area);
        db.update("DELETE FROM activity_areas WHERE id=?", area);
    }

    @Test void animalOptionsArePublicSafeStableAndFilteredBeforePagination() throws Exception {
        Actor user = actor();
        assertThat(ports.stream().filter(p -> p.supports("ANIMAL")).count()).isEqualTo(1);
        call(get("/api/v1/community/reference-options").param("type","ANIMAL"),null,null,401);
        JsonNode one = options(user,prefix,0,1), two = options(user,prefix,1,1), empty = options(user,prefix,2,1);
        assertThat(one.path("total").asLong()).isEqualTo(2);
        assertThat(two.path("total").asLong()).isEqualTo(2);
        assertThat(empty.path("total").asLong()).isEqualTo(2);
        assertThat(empty.path("items").size()).isZero();
        assertThat(List.of(one.path("items").get(0).path("id").asLong(),two.path("items").get(0).path("id").asLong())).containsExactlyInAnyOrder(first,second);
        assertThat(options(user,prefix,0,1)).isEqualTo(one);
        for (JsonNode row : options(user,prefix,0,20).path("items")) {
            assertThat(row.path("type").asText()).isEqualTo("ANIMAL");
            assertThat(row.path("id").asLong()).isEqualTo(row.path("animalId").asLong());
            assertThat(row.path("label").asText()).startsWith(prefix);
            assertThat(row.toString()).doesNotContain("private-location-canary", "public-area-canary", "appearance-canary");
            assertThat(row.size()).isEqualTo(4);
        }
        assertThat(options(user,Long.toString(unnamed),0,20).path("items").get(0).path("label").asText()).isEqualTo("动物 #"+unnamed);
        assertThat(options(user,Long.toString(archived),0,20).path("total").asLong()).isZero();
        assertThat(options(user,Long.toString(deceased),0,20).path("total").asLong()).isZero();
        call(get("/api/v1/community/reference-options").param("type","ANIMAL").param("q","x".repeat(81)),user,null,400);
        call(get("/api/v1/community/reference-options").param("type","ANIMAL").param("size","21"),user,null,400);
        assertThat(options(user,"private-location-canary",0,20).path("total").asLong()).isZero();
        // This path needs no publish-rate Redis call and verifies actual follow writes.
        call(put("/api/v1/community/animal-follows/"+first),user,null,200);
        call(put("/api/v1/community/animal-follows/"+first),user,null,200);
        call(put("/api/v1/community/animal-follows/"+archived),user,null,404);
        assertThat(call(get("/api/v1/community/animal-follows"),user,null,200).path("total").asLong()).isEqualTo(1);
        db.update("UPDATE animals SET status='ARCHIVED' WHERE id=?",first);
        call(delete("/api/v1/community/animal-follows/"+first),user,null,200);
        assertThat(call(get("/api/v1/community/animal-follows"),user,null,200).path("total").asLong()).isZero();
    }

    @Test void rescueOptionsAndDirectReferenceCheckUseDatabaseFacts() throws Exception {
        Actor author=actor(), reviewer=actor("VOLUNTEER");
        long event=rescue(reviewer,first), cancelled=rescue(reviewer,first), hidden=rescue(reviewer,unnamed);
        db.update("UPDATE rescue_cases SET status='CANCELLED' WHERE id=?",cancelled);
        db.update("UPDATE animals SET status='ARCHIVED' WHERE id=?",unnamed);
        var options=rescueOptions(author,Long.toString(first),0,1);
        assertThat(options.path("total").asLong()).isEqualTo(1);
        assertThat(options.path("items").get(0).path("id").asLong()).isEqualTo(event);
        assertThat(options.path("items").get(0).path("animalId").asLong()).isEqualTo(first);
        assertThat(options.toString()).doesNotContain("private-summary-canary");
        assertThat(rescueOptions(author,Long.toString(hidden),0,20).path("total").asLong()).isZero();
        var adapter=ports.stream().filter(p->p.supports("RESCUE")).findFirst().orElseThrow();
        var current=new CurrentUser(author.id(),Set.of("USER"));
        assertThat(adapter.requirePublicReference(current,"RESCUE",event).animalId()).isEqualTo(first);
        assertThatThrownBy(()->adapter.requirePublicReference(current,"RESCUE",cancelled)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(()->adapter.requirePublicReference(current,"RESCUE",hidden)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(()->adapter.requirePublicReference(current,"RESCUE",id())).isInstanceOf(BusinessException.class);
    }

    @Test void realCommunityPublicationFollowAndRejectionHaveCorrectTransactionSemantics() throws Exception {
        Actor user = actor();
        String missingId = Long.toString(id());
        for (long invalid : List.of(archived,deceased,Long.parseLong(missingId))) {
            assertThat(call(post("/api/v1/community/posts").header("Idempotency-Key",UUID.randomUUID().toString()),user,body(invalid),404).path("code").asText()).isEqualTo("NOT_FOUND");
            call(put("/api/v1/community/animal-follows/"+invalid),user,null,404);
        }
        assertThat(db.queryForObject("SELECT COUNT(*) FROM community_posts WHERE author_id=?",Integer.class,user.id())).isZero();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM animal_follows WHERE user_id=?",Integer.class,user.id())).isZero();
        assertThat(communityEvents(user.id())).isZero();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM idempotency_records WHERE user_id=?",Integer.class,user.id())).isZero();
        long postId = call(post("/api/v1/community/posts").header("Idempotency-Key",UUID.randomUUID().toString()),user,body(first),201).path("id").asLong();
        JsonNode post = call(get("/api/v1/community/posts/"+postId),null,null,200);
        assertThat(post.path("animalId").asLong()).isEqualTo(first);
        assertThat(post.path("referenceId").asLong()).isEqualTo(first);
        call(put("/api/v1/community/animal-follows/"+first),user,null,200);
        call(put("/api/v1/community/animal-follows/"+first),user,null,200);
        assertThat(call(get("/api/v1/community/animal-follows"),user,null,200).path("total").asLong()).isEqualTo(1);
        assertThat(call(get("/api/v1/community/posts?followedAnimals=true"),user,null,200).path("items").get(0).path("id").asLong()).isEqualTo(postId);
        db.update("UPDATE animals SET status='ARCHIVED' WHERE id=?",first);
        call(put("/api/v1/community/animal-follows/"+first),user,null,404);
        call(delete("/api/v1/community/animal-follows/"+first),user,null,200);
        call(delete("/api/v1/community/animal-follows/"+first),user,null,200);
        assertThat(call(get("/api/v1/community/posts?followedAnimals=true"),user,null,200).path("total").asLong()).isZero();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE operator_id=? AND target_type='ANIMAL_FOLLOW'",Integer.class,user.id())).isEqualTo(2);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM community_post_history WHERE post_id=?",Integer.class,postId)).isEqualTo(1);
    }

    @Test void rescueReferenceUsesRealCaseOwnershipStatusAndPublicAnimalVisibility() throws Exception {
        Actor author = actor(), reviewer = actor("VOLUNTEER");
        assertThat(ports.stream().filter(p -> p.supports("RESCUE")).count()).isEqualTo(1);
        long event = rescue(reviewer,first), another = rescue(reviewer,second), cancelled = rescue(reviewer,first), hidden = rescue(reviewer,unnamed);
        db.update("UPDATE rescue_cases SET status='CANCELLED' WHERE id=?",cancelled);
        db.update("UPDATE animals SET status='ARCHIVED' WHERE id=?",unnamed);
        var options = rescueOptions(author,Long.toString(first),0,1);
        assertThat(options.path("total").asLong()).isEqualTo(1);
        JsonNode row = options.path("items").get(0);
        assertThat(row.path("id").asLong()).isEqualTo(event);
        assertThat(row.path("animalId").asLong()).isEqualTo(first);
        assertThat(row.toString()).doesNotContain("private-summary-canary", "facts", "measures", "contact", "location");
        assertThat(row.size()).isEqualTo(4);
        assertThat(rescueOptions(author,Long.toString(first),1,1).path("items").size()).isZero();
        assertThat(rescueOptions(author,Long.toString(cancelled),0,20).path("total").asLong()).isZero();
        assertThat(rescueOptions(author,Long.toString(hidden),0,20).path("total").asLong()).isZero();
        assertThat(call(post("/api/v1/community/posts").header("Idempotency-Key",UUID.randomUUID().toString()),author,rescueBody(first,another),400).path("code").asText()).isEqualTo("REFERENCE_ANIMAL_MISMATCH");
        assertThat(call(post("/api/v1/community/posts").header("Idempotency-Key",UUID.randomUUID().toString()),author,rescueBody(first,cancelled),403).path("code").asText()).isEqualTo("REFERENCE_FORBIDDEN");
        call(post("/api/v1/community/posts").header("Idempotency-Key",UUID.randomUUID().toString()),author,rescueBody(first,hidden),404);
        call(post("/api/v1/community/posts").header("Idempotency-Key",UUID.randomUUID().toString()),author,rescueBody(first,id()),404);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM community_posts WHERE author_id=?",Integer.class,author.id())).isZero();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM idempotency_records WHERE user_id=?",Integer.class,author.id())).isZero();
        assertThat(communityEvents(author.id())).isZero();
        long postId = call(post("/api/v1/community/posts").header("Idempotency-Key",UUID.randomUUID().toString()),author,rescueBody(first,event),201).path("id").asLong();
        JsonNode post = call(get("/api/v1/community/posts/"+postId),null,null,200);
        assertThat(post.path("referenceType").asText()).isEqualTo("RESCUE");
        assertThat(post.path("referenceId").asLong()).isEqualTo(event);
        call(put("/api/v1/community/posts/"+postId),author,Map.of("content","错误动物","version",0,"animalId",second),400);
        call(put("/api/v1/community/posts/"+postId),reviewer,Map.of("content","越权编辑","version",0,"clearExtraReference",true),403);
        call(put("/api/v1/community/posts/"+postId),author,Map.of("content","取消事件","version",0,"rescueEventId",cancelled),403);
        call(put("/api/v1/community/posts/"+postId),author,Map.of("content","隐藏事件","version",0,"rescueEventId",hidden),404);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM community_post_history WHERE post_id=?",Integer.class,postId)).isEqualTo(1);
        assertThat(communityEvents(author.id())).isEqualTo(1);
        assertThat(communityEvents(reviewer.id())).isZero();
        call(put("/api/v1/community/posts/"+postId),author,Map.of("content","取消补充关联","version",0,"clearExtraReference",true),200);
        assertThat(call(get("/api/v1/community/posts/"+postId),null,null,200).path("referenceType").asText()).isEqualTo("ANIMAL");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM community_post_history WHERE post_id=?",Integer.class,postId)).isEqualTo(2);
    }

    private int communityEvents(long user) {
        return db.queryForObject("""
                SELECT COUNT(*) FROM notification_outbox WHERE recipient_id=? AND event_type LIKE 'community.%'
                """, Integer.class, user);
    }

    private Map<String,Object> body(long animal) { return Map.of("postType","UPDATE","content","真实公开关联","animalId",animal,"visibility","PUBLIC"); }
    private JsonNode options(Actor user,String q,int page,int size) throws Exception {
        return call(get("/api/v1/community/reference-options").param("type","ANIMAL").param("q",q).param("page",Integer.toString(page)).param("size",Integer.toString(size)),user,null,200);
    }
    private JsonNode rescueOptions(Actor user,String q,int page,int size) throws Exception {
        return call(get("/api/v1/community/reference-options").param("type","RESCUE").param("q",q).param("page",Integer.toString(page)).param("size",Integer.toString(size)),user,null,200);
    }
    private Map<String,Object> rescueBody(long animal,long event) {
        var body = new HashMap<>(body(animal)); body.put("rescueEventId",event); return body;
    }
    private long rescue(Actor actor,long animal) throws Exception {
        return call(post("/api/v1/rescue-cases").header("Idempotency-Key",UUID.randomUUID().toString()),actor,
                Map.of("animalId",animal,"urgency","HIGH","summary","private-summary-canary"),201).path("id").asLong();
    }
    private long id() { return random.nextLong(1, 1L << 53); }
    private long animal(String name,String status) {
        long id = id();
        db.update("INSERT INTO animals(id,area_id,display_name,species,appearance,status,created_at,updated_at) VALUES(?,?,?,'CAT','appearance-canary',?,'2026-01-01 00:00:00','2026-01-01 00:00:00')",id,area,name,status);
        return id;
    }
    private Actor actor() throws Exception { return actor("USER"); }
    private Actor actor(String role) throws Exception {
        var body = Map.of("username","b"+UUID.randomUUID().toString().replace("-",""),"password","reference-test-123","nickname","reference test");
        long id = call(post("/api/v1/auth/register"),null,body,201).path("id").asLong();
        users.add(id);
        if (!role.equals("USER")) db.update("INSERT INTO user_roles(user_id,role_id) SELECT ?,id FROM roles WHERE code=?",id,role);
        return new Actor(id,call(post("/api/v1/auth/login"),null,body,200).path("accessToken").asText());
    }
    private JsonNode call(MockHttpServletRequestBuilder request, Actor actor, Object body, int expected) throws Exception {
        if (actor != null) request.header("Authorization","Bearer "+actor.token());
        if (body != null) request.contentType("application/json").content(json.writeValueAsBytes(body));
        request.header("X-Request-Id","ref76-"+UUID.randomUUID());
        request.with(r -> {r.setRemoteAddr(UUID.randomUUID().toString());return r;});
        var response = mvc.perform(request).andReturn().getResponse();
        assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(expected);
        return json.readTree(response.getContentAsByteArray());
    }
}
