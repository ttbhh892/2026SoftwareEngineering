package com.campus.animal;

import com.campus.animal.support.api.*;
import com.campus.animal.support.web.BusinessException;
import com.fasterxml.jackson.databind.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "spring.datasource.url=${CAMPUS_TEST_DB_URL:jdbc:tc:mysql:8.4:///campus_test}",
    "spring.datasource.username=${CAMPUS_TEST_DB_USER:test}",
    "spring.datasource.password=${CAMPUS_TEST_DB_PASSWORD:test}"
})
@AutoConfigureMockMvc
class MemberAIntegrationTests {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    @Autowired com.campus.animal.auth.api.UserAccessPort access;
    @Autowired AuditPort audit;
    @Autowired OutboxPort outbox;
    @Autowired IdempotencyPort keys;
    @Autowired TransactionTemplate tx;

    private static final String AUTH = "/api/v1/auth/";
    private static final String APPLY = "/api/v1/volunteer-applications";
    private static final String ADMIN = "/api/v1/admin/volunteer-applications";
    private static final String FORM = """
            {"capabilities":["FEEDING"],"reason":"test"}
            """;

    private JsonNode send(String path, String body, String token, int expected) throws Exception {
        var request = post(path).contentType("application/json").content(body)
                .with(req -> { req.setRemoteAddr("test-" + body.hashCode()); return req; });
        if (token != null) request.header("Authorization", "Bearer " + token);
        var response = mvc.perform(request).andExpect(status().is(expected)).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray());
    }

    private String credentials(String name) {
        return """
                {"username":"%s","password":"campus-test-123","nickname":"test","roles":["ADMIN"]}
                """.formatted(name);
    }

    private String account(boolean admin) throws Exception {
        String body = credentials(UUID.randomUUID().toString());
        long id = send(AUTH + "register", body, null, 201).get("id").asLong();
        if (admin) db.update("INSERT INTO user_roles(user_id, role_id) VALUES(?,4)", id);
        return send(AUTH + "login", body, null, 200).get("accessToken").asText();
    }

    @Test
    void authenticationAndRotation() throws Exception {
        String body = credentials(UUID.randomUUID().toString());
        long id = send(AUTH + "register", body, null, 201).get("id").asLong();
        assertThat(db.queryForObject("SELECT password_hash FROM users WHERE id=?", String.class, id))
                .startsWith("$2").doesNotContain("campus-test");
        send(AUTH + "register", body, null, 409);
        send(AUTH + "login", body.replace("test-123", "test-456"), null, 401);
        var pair = send(AUTH + "login", body, null, 200);
        String refresh = json.writeValueAsString(Map.of("refreshToken", pair.get("refreshToken")));
        String next = send(AUTH + "refresh", refresh, null, 200).get("accessToken").asText();
        send(AUTH + "refresh", refresh, null, 401);
        send(AUTH + "logout", "", pair.get("accessToken").asText(), 401);
        send(AUTH + "logout", "", next, 204);
        send(AUTH + "logout", "", next, 401);
        String active = send(AUTH + "login", body, null, 200).get("accessToken").asText();
        db.update("UPDATE users SET status='DISABLED' WHERE id=?", id);
        send(AUTH + "logout", "", active, 401);
        send(AUTH + "login", body, null, 401);
    }

    @Test
    void accessRules() throws Exception {
        mvc.perform(get(AUTH + "me").header("Authorization","Bearer invalid").header("X-Request-Id","r1"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.requestId").value("r1"));
        mvc.perform(get(AUTH + "me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/animals")).andExpect(result -> assertThat(result.getResponse().getStatus()).isIn(200, 404));
        mvc.perform(get("/api/v1/animals/1")).andExpect(result -> assertThat(result.getResponse().getStatus()).isIn(200, 404));
        mvc.perform(post("/api/v1/animals")).andExpect(status().isUnauthorized());
    }

    @Test
    void reviewAndImmediateRoleChange() throws Exception {
        String user = account(false);
        String admin = account(true);
        send(APPLY, FORM.replace("FEEDING", "INVALID"), user, 422);
        long id = send(APPLY, FORM, user, 201).get("id").asLong();
        send(APPLY, FORM, user, 409);
        mvc.perform(get(ADMIN).header("Authorization", "Bearer " + admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray()).andExpect(jsonPath("$.size").value(20));
        mvc.perform(get(ADMIN + "?size=101").header("Authorization", "Bearer " + admin))
                .andExpect(status().isBadRequest());
        String approve = """
                {"decision":"APPROVE","reason":"ok","version":0}
                """;
        String path = ADMIN + "/" + id + "/review";
        assertThat(send(path, approve, user, 403).get("requestId").asText()).isNotEmpty();
        send(path, approve.replace(":0", ":1"), admin, 409);
        long applicant = db.queryForObject("SELECT applicant_id FROM volunteer_applications WHERE id=?", Long.class, id);
        assertThat(access.hasCapability(applicant, "FEEDING")).isFalse();
        send(path, approve, admin, 200);
        assertThat(access.hasCapability(applicant, "FEEDING")).isTrue();
        assertThat(access.hasCapability(applicant, "TRANSPORT")).isFalse();
        send(path, approve, admin, 409);
        mvc.perform(get(AUTH + "me").header("Authorization","Bearer " + user))
                .andExpect(jsonPath("$.roles").value(org.hamcrest.Matchers.hasItem("VOLUNTEER")));
        mvc.perform(get(APPLY + "/me").header("Authorization","Bearer " + user))
                .andExpect(jsonPath("$[0].status").value("APPROVED"));
        assertThat(db.queryForObject("""
                SELECT capability FROM volunteer_capabilities c JOIN volunteer_applications v
                ON v.applicant_id=c.user_id WHERE v.id=?
                """, String.class, id)).isEqualTo("FEEDING");
    }

    @Test
    void rejectionCanBeResubmitted() throws Exception {
        String token = account(false);
        long id = send(APPLY, FORM, token, 201).get("id").asLong();
        send(ADMIN + "/" + id + "/review", """
                {"decision":"REJECT","reason":"missing","version":0}
                """, account(true), 200);
        mvc.perform(get(APPLY + "/me").header("Authorization","Bearer " + token))
                .andExpect(jsonPath("$[0].reviewReason").value("missing"));
        send(APPLY, FORM, token, 201);
    }

    record Reply(long id) {}

    @Test
    void concurrentRetriesUseOneResult() throws Exception {
        String key = UUID.randomUUID().toString();
        var ctx = new IdempotencyPort.IdempotencyContext(1, "/test", key, "same",
                Duration.ofHours(1), Reply.class, 201);
        var calls = new AtomicInteger();
        var pool = Executors.newFixedThreadPool(5);
        var start = new CyclicBarrier(5);
        try {
            List<Future<Reply>> futures = new ArrayList<>();
            for (int i = 0; i < 5; i++) {
                futures.add(pool.submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    return keys.execute(ctx, () -> new Reply(calls.incrementAndGet()));
                }));
            }
            for (var future : futures) assertThat(future.get(10, TimeUnit.SECONDS)).isEqualTo(new Reply(1));
            assertThat(calls.get()).isOne();
        } finally {
            pool.shutdownNow();
        }
        var conflict = new IdempotencyPort.IdempotencyContext(1, "/test", key, "different", Duration.ofDays(1));
        assertThatThrownBy(() -> keys.execute(conflict, () -> "not called"))
                .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.status().value()).isEqualTo(409));
        var other = new IdempotencyPort.IdempotencyContext(2, "/test", key, "same", Duration.ofHours(1));
        var path = new IdempotencyPort.IdempotencyContext(1, "/other", key, "same", Duration.ofHours(1));
        assertThat(keys.execute(other, () -> "second user")).isEqualTo("second user");
        assertThat(keys.execute(path, () -> "other path")).isEqualTo("other path");
        db.update("UPDATE idempotency_records SET expires_at='2020-01-01' WHERE idempotency_key=?", key);
        assertThat(keys.execute(conflict, () -> "new")).isEqualTo("new");
    }

    @Test
    void callerRollbackIncludesBusinessAuditOutboxAndReplay() {
        String trace = UUID.randomUUID().toString();
        var ctx = new IdempotencyPort.IdempotencyContext(1, "/test", trace, "digest", Duration.ofHours(1));
        java.util.function.Supplier<String> action = () -> {
            db.update("INSERT INTO roles(id,code,name) VALUES(?,?,?)",
                    com.baomidou.mybatisplus.core.toolkit.IdWorker.getId(), trace, "test");
            audit.record(new AuditPort.AuditRecord(1, "CREATE", "TEST", 1, "OK", null, trace));
            outbox.append(new OutboxPort.DomainEvent(trace, "Created", 1, Instant.now(), trace, 1, Map.of("id",1)));
            return "ok";
        };
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            keys.execute(ctx, action);
            throw new IllegalStateException("rollback");
        })).hasMessage("rollback");
        assertCounts(trace, 0);
        assertThat(keys.execute(ctx, action)).isEqualTo("ok");
        assertThat(keys.execute(ctx, action)).isEqualTo("ok");
        assertCounts(trace, 1);
    }

    private void assertCounts(String trace, int expected) {
        for (String table : List.of("roles WHERE code", "audit_logs WHERE request_id",
                "notification_outbox WHERE trace_id", "idempotency_records WHERE idempotency_key")) {
            assertThat(db.queryForObject("SELECT count(*) FROM " + table + "=?", Integer.class, trace))
                    .isEqualTo(expected);
        }
    }

    @Test
    void limitBeforeCredentialCheck() throws Exception {
        for (int i = 0; i < 21; i++) {
            mvc.perform(post(AUTH + "login").with(req -> { req.setRemoteAddr("192.0.2.9"); return req; })
                    .contentType("application/json").content(credentials("missing-user")))
                    .andExpect(status().is(i < 20 ? 401 : 429));
        }
    }
    @Test
    void parallelApplicationsAndReviewsUseOneTransition() throws Exception {
        String user = account(false);
        String admin = account(true);
        concurrentPosts(APPLY, FORM, user, 201);
        long id = json.readTree(mvc.perform(get(APPLY + "/me").header("Authorization", "Bearer " + user))
                .andReturn().getResponse().getContentAsByteArray()).get(0).get("id").asLong();
        concurrentPosts(ADMIN + "/" + id + "/review", """
                {"decision":"APPROVE","reason":"ok","version":0}
                """, admin, 200);
        assertThat(db.queryForObject("""
                SELECT count(*) FROM notification_outbox
                WHERE JSON_UNQUOTE(JSON_EXTRACT(payload, '$.applicationId'))=?
                """, Integer.class, Long.toString(id))).isOne();
    }

    @Test
    void rejectsOversizedPasswordsAndSelfReview() throws Exception {
        String body = credentials(UUID.randomUUID().toString());
        send(AUTH + "register", body.replace("campus-test-123", "中".repeat(25)), null, 400);
        send(AUTH + "register", body.replace("campus-test-123", "a".repeat(73)), null, 400);
        String admin = account(true);
        long id = send(APPLY, FORM, admin, 201).get("id").asLong();
        send(ADMIN + "/" + id + "/review", """
                {"decision":"APPROVE","reason":"self","version":0}
                """, admin, 403);
        assertThat(db.queryForObject("SELECT status FROM volunteer_applications WHERE id=?", String.class, id))
                .isEqualTo("PENDING");
        assertThat(db.queryForObject("SELECT count(*) FROM audit_logs WHERE target_id=? AND action='APPROVE'",
                Integer.class, id)).isZero();
    }

    private static final String USERS = "/api/v1/admin/users";
    private static final String CHANGE = """
            {"reason":"account review","version":0}
            """;

    @Test
    void disableRevokesEverySessionAndRestoreRequiresLogin() throws Exception {
        String name = UUID.randomUUID().toString();
        String body = credentials(name);
        long id = send(AUTH + "register", body, null, 201).get("id").asLong();
        String path = USERS + "/" + id;
        var first = send(AUTH + "login", body, null, 200);
        String user = first.get("accessToken").asText();
        String second = send(AUTH + "login", body, null, 200).get("accessToken").asText();
        String refresh = json.writeValueAsString(Map.of("refreshToken", first.get("refreshToken")));
        String admin = account(true);
        mvc.perform(get(USERS).header("Authorization", "Bearer " + user)).andExpect(status().isForbidden());
        send(path + "/disable", CHANGE, user, 403);
        send(path + "/disable", CHANGE.replace("account review"," "), admin, 400);
        concurrentPosts(path + "/disable", CHANGE, admin, 200);
        assertThat(access.getAccess(id).active()).isFalse();
        send(AUTH + "login", body, null, 401);
        send(AUTH + "refresh", refresh, null, 401);
        send(APPLY, FORM, user, 401);
        mvc.perform(get(USERS).param("keyword", name).param("status","DISABLED")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].version").value(1))
                .andExpect(jsonPath("$.items[0].passwordHash").doesNotExist())
                .andExpect(jsonPath("$.items[0].contactCiphertext").doesNotExist());
        send(path + "/restore", CHANGE, admin, 409);
        send(path + "/restore", CHANGE.replace(":0",":1"), admin, 200);
        send(APPLY, FORM, user, 401);
        send(APPLY, FORM, second, 401);
        send(AUTH + "refresh", refresh, null, 401);
        String fresh = send(AUTH + "login", body, null, 200).get("accessToken").asText();
        mvc.perform(get(path + "/history").header("Authorization","Bearer " + fresh))
                .andExpect(status().isForbidden());
        mvc.perform(get(path + "/history").header("Authorization","Bearer " + admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].action").value("RESTORE"))
                .andExpect(jsonPath("$.items[1].reason").value("account review"));
        assertThat(db.queryForObject("SELECT count(*) FROM notification_outbox WHERE recipient_id=?",
                Integer.class, id)).isEqualTo(2);
    }

    @Test
    void administratorCannotDisableSelfAndRollbackKeepsSession() throws Exception {
        String admin = account(true);
        long me = identity(admin);
        send(USERS + "/" + me + "/disable", CHANGE, admin, 409);
        String user = account(false);
        long id = identity(user);
        tx.executeWithoutResult(status -> {
            try {
                send(USERS + "/" + id + "/disable", CHANGE, admin, 200);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            assertThat(access.getAccess(id).active()).isFalse();
            status.setRollbackOnly();
        });
        assertThat(identity(user)).isEqualTo(id);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE target_id=?", Integer.class, id)).isZero();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM notification_outbox WHERE recipient_id=?",
                Integer.class, id)).isZero();
    }

    @Test
    void concurrentAdministratorsCannotDisableEachOther() throws Exception {
        String first = account(true);
        String second = account(true);
        long a = identity(first);
        long b = identity(second);
        var barrier = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var left = pool.submit(() -> disableAfterBarrier(first, b, barrier));
            var right = pool.submit(() -> disableAfterBarrier(second, a, barrier));
            assertThat(List.of(left.get(10, TimeUnit.SECONDS), right.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 401);
            assertThat(db.queryForObject("SELECT count(*) FROM users WHERE id IN (?,?) AND status='ACTIVE'",
                    Integer.class, a, b)).isOne();
        } finally {
            pool.shutdownNow();
        }
    }

    private int disableAfterBarrier(String token, long id, CyclicBarrier barrier) throws Exception {
        barrier.await(5, TimeUnit.SECONDS);
        return mvc.perform(post(USERS + "/" + id + "/disable").header("Authorization", "Bearer " + token)
                .contentType("application/json").content(CHANGE)).andReturn().getResponse().getStatus();
    }

    @Test
    void moderatorHasNoAccountPowersAndBadQueriesFail() throws Exception {
        String moderator = account(false);
        long id = identity(moderator);
        db.update("INSERT INTO user_roles(user_id,role_id) VALUES(?,3)", id);
        String admin = account(true);
        send(USERS + "/" + identity(admin) + "/disable", CHANGE, moderator, 403);
        send(USERS + "/0/disable", CHANGE, admin, 404);
        mvc.perform(get(USERS).param("status","OTHER").header("Authorization", "Bearer " + admin))
                .andExpect(status().isBadRequest());
        mvc.perform(get(USERS).param("size","101").header("Authorization", "Bearer " + admin))
                .andExpect(status().isBadRequest());
    }

    private long identity(String token) throws Exception {
        return json.readTree(mvc.perform(get(AUTH + "me").header("Authorization","Bearer " + token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray()).get("userId").asLong();
    }

    private void concurrentPosts(String path, String body, String token, int success) throws Exception {
        var start = new CyclicBarrier(2);
        Callable<Integer> postOnce = () -> {
            start.await(5, TimeUnit.SECONDS);
            return mvc.perform(post(path).header("Authorization", "Bearer " + token)
                    .contentType("application/json").content(body)).andReturn().getResponse().getStatus();
        };
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(postOnce);
            var second = pool.submit(postOnce);
            assertThat(List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(success, 409);
        } finally {
            pool.shutdownNow();
        }
    }
}
