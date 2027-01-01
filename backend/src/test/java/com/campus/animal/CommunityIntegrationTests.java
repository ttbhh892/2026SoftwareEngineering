package com.campus.animal;

import com.campus.animal.community.CommunityPosts;
import com.campus.animal.community.api.*;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import com.campus.animal.support.api.CurrentUser;
import com.fasterxml.jackson.databind.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

@SpringBootTest(properties={
    "spring.datasource.url=${CAMPUS_COMMUNITY_TEST_DB_URL:jdbc:tc:mysql:8.4:///campus_community_test}",
    "spring.datasource.username=${CAMPUS_TEST_DB_USER:test}",
    "spring.datasource.password=${CAMPUS_TEST_DB_PASSWORD:test}"})
@AutoConfigureMockMvc
@Testcontainers
class CommunityIntegrationTests {
    @Container static GenericContainer<?> redis = new GenericContainer<>("redis:8.4-alpine").withExposedPorts(6379);
    @DynamicPropertySource static void redisProperties(DynamicPropertyRegistry r) {
        r.add("spring.data.redis.host", redis::getHost);
        r.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
        r.add("spring.data.redis.password", () -> "");
    }
    // Contract doubles ONLY in test context. These do not prove B/D implementations exist or work.
    // Replace both B-domain beans explicitly; keep the existing three-type contract double isolated.
    @MockitoBean(name="animalCommunityReferenceAdapter") CommunityReferencePort referencePort;
    @MockitoBean(name="rescueCommunityReferenceAdapter") CommunityReferencePort unusedRescuePort;
    @MockitoBean CommunityMediaPort mediaPort;
    @MockitoBean CommunityContentPolicy contentPolicy;
    @Autowired CommunityMediaAccessPort mediaAccess;
    @BeforeEach void contracts() {
        when(referencePort.supports(anyString())).thenReturn(true);
        when(referencePort.requirePublicReference(any(),anyString(),anyLong())).thenAnswer(a -> {
            String type=a.getArgument(1);long id=a.getArgument(2);
            return new CommunityReferencePort.Reference(type,id,type.equals("ANIMAL")?id:1000001L,"公开测试对象");
        });
        when(referencePort.searchPublic(any(),anyString(),anyString(),anyInt(),anyInt())).thenAnswer(a -> {
            String type=a.getArgument(1);int page=a.getArgument(3),size=a.getArgument(4);
            return new CommunityReferencePort.ReferencePage(page==0?List.of(new CommunityReferencePort.Reference(type,1000001L,1000001L,"公开测试对象")):List.of(),page,size,1);
        });
        when(mediaPort.available()).thenReturn(false);
    }
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    @Autowired CommunityPosts posts;
    @Autowired TransactionTemplate tx;
    record Actor(long id,String token) {}
    private Actor actor()throws Exception {
        String name="c"+UUID.randomUUID().toString().replace("-","");
        String body=json.writeValueAsString(Map.of("username",name,"nickname","community test","password","community-test-123"));
        var registered=call("POST","/api/v1/auth/register",body,null,null,201);
        var pair=call("POST","/api/v1/auth/login",body,null,null,200);
        return new Actor(registered.get("id").asLong(),pair.get("accessToken").asText());
    }
    private JsonNode call(String method,String path,Object body,String token,String key,int expected)throws Exception {
        var req=switch(method){case "POST"->post(path);case "PUT"->put(path);case "DELETE"->delete(path);default->get(path);};
        if(body!=null)req.contentType("application/json").content(body instanceof String s?s:json.writeValueAsString(body));
        if(token!=null)req.header("Authorization","Bearer "+token);
        if(key!=null)req.header("Idempotency-Key",key);
        req.header("X-Request-Id","community-test-"+UUID.randomUUID());
        req.with(r->{r.setRemoteAddr("community-test-"+Objects.hashCode(token)+Objects.hashCode(body));return r;});
        var res=mvc.perform(req).andReturn().getResponse();
        assertThat(res.getStatus()).as(method+" "+path+" "+res.getContentAsString()).isEqualTo(expected);
        return res.getContentAsByteArray().length==0?json.nullNode():json.readTree(res.getContentAsByteArray());
    }
    private Map<String,Object> create(String content){return Map.of("postType","UPDATE","content",content,"topics",List.of("校园日常"),"visibility","PUBLIC","animalId",1000001L,"mediaIds",List.of());}
    private long publish(Actor actor,String text)throws Exception{return call("POST","/api/v1/community/posts",create(text),actor.token,UUID.randomUUID().toString(),201).get("id").asLong();}
    @Test void publicLifecycleOwnershipVersionAndHistory()throws Exception {
        var owner=actor();var other=actor();String key=UUID.randomUUID().toString();var body=create("晒太阳的午后");
        long id=call("POST","/api/v1/community/posts",body,owner.token,key,201).get("id").asLong();
        assertThat(call("POST","/api/v1/community/posts",body,owner.token,key,201).get("id").asLong()).isEqualTo(id);
        call("POST","/api/v1/community/posts",create("changed"),owner.token,key,409);
        assertThat(call("GET","/api/v1/community/posts/"+id,null,null,null,200).get("content").asText()).isEqualTo("晒太阳的午后");
        call("PUT","/api/v1/community/posts/"+id,Map.of("content","篡改","topics",List.of(),"version",0),other.token,null,403);
        call("DELETE","/api/v1/community/posts/"+id+"?version=0",null,other.token,null,403);
        call("GET","/api/v1/community/posts/"+id+"/history",null,other.token,null,404);
        call("GET","/api/v1/community/posts?view=MINE",null,null,null,401);
        call("PUT","/api/v1/community/posts/"+id,Map.of("content","补充观察","topics",List.of("校园日常"),"version",0),owner.token,null,200);
        call("PUT","/api/v1/community/posts/"+id,Map.of("content","旧版本","topics",List.of(),"version",0),owner.token,null,409);
        call("DELETE","/api/v1/community/posts/"+id+"?version=1",null,owner.token,null,200);
        call("GET","/api/v1/community/posts/"+id,null,null,null,404);
        var mine=call("GET","/api/v1/community/posts?view=MINE",null,owner.token,null,200);
        assertThat(mine.get("items").get(0).get("status").asText()).isEqualTo("DELETED");
        assertThat(call("GET","/api/v1/community/posts/"+id+"/history",null,owner.token,null,200).get("total").asLong()).isEqualTo(3);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE target_type='COMMUNITY_POST' AND target_id=?",Integer.class,id)).isEqualTo(3);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM notification_outbox WHERE recipient_id=?",Integer.class,owner.id)).isEqualTo(3);
    }
    @Test void invalidAndUnavailableCapabilitiesFailClosed()throws Exception {
        var owner=actor();
        call("POST","/api/v1/community/posts",create(" "),owner.token,UUID.randomUUID().toString(),400);
        call("POST","/api/v1/community/posts",create("a".repeat(5001)),owner.token,UUID.randomUUID().toString(),400);
        var missing=new HashMap<>(create("missing"));missing.remove("animalId");call("POST","/api/v1/community/posts",missing,owner.token,UUID.randomUUID().toString(),400);
        when(referencePort.supports(anyString())).thenReturn(false);
        var related=new HashMap<>(create("related"));related.put("animalId",123);
        assertThat(call("POST","/api/v1/community/posts",related,owner.token,UUID.randomUUID().toString(),503).get("code").asText()).isEqualTo("REFERENCE_SERVICE_UNAVAILABLE");
        when(referencePort.supports(anyString())).thenReturn(true);
        var media=new HashMap<>(create("image"));media.put("mediaIds",List.of(123));
        assertThat(call("POST","/api/v1/community/posts",media,owner.token,UUID.randomUUID().toString(),503).get("code").asText()).isEqualTo("COMMUNITY_MEDIA_UNAVAILABLE");
        var diary=new HashMap<>(create("diary"));diary.put("postType","ADOPTION_DIARY");call("POST","/api/v1/community/posts",diary,owner.token,UUID.randomUUID().toString(),503);
        var restricted=new HashMap<>(create("restricted"));restricted.put("visibility","RELATED_VOLUNTEERS");call("POST","/api/v1/community/posts",restricted,owner.token,UUID.randomUUID().toString(),503);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM community_posts WHERE author_id=?",Integer.class,owner.id)).isZero();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM idempotency_records WHERE user_id=?",Integer.class,owner.id)).isZero();
    }
    @Test void quotaAppliesToNewPublicationNotIdempotentReplay()throws Exception {
        var owner=actor();String key=UUID.randomUUID().toString();var body=create("one");
        call("POST","/api/v1/community/posts",body,owner.token,key,201);
        for(int i=0;i<4;i++)publish(owner,"quota-"+i);
        call("POST","/api/v1/community/posts",body,owner.token,key,201);
        call("POST","/api/v1/community/posts",create("sixth"),owner.token,UUID.randomUUID().toString(),429);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM community_posts WHERE author_id=?",Integer.class,owner.id)).isEqualTo(5);
    }
    @Test void concurrentEditAllowsOneVersionAndPreservesHistory()throws Exception {
        var owner=actor();long id=publish(owner,"before");var pool=Executors.newFixedThreadPool(2);
        try {
            var futures=new ArrayList<Future<Integer>>();
            for(int i=0;i<2;i++){final int n=i;futures.add(pool.submit(()->mvc.perform(put("/api/v1/community/posts/"+id).header("Authorization","Bearer "+owner.token).contentType("application/json").content(json.writeValueAsString(Map.of("content","concurrent-"+n,"topics",List.of(),"version",0)))).andReturn().getResponse().getStatus()));}
            var statuses=new ArrayList<Integer>();for(var future:futures)statuses.add(future.get(10,TimeUnit.SECONDS));
            assertThat(statuses).containsExactlyInAnyOrder(200,409);
            assertThat(db.queryForObject("SELECT COUNT(*) FROM community_post_history WHERE post_id=?",Integer.class,id)).isEqualTo(2);
        } finally {pool.shutdownNow();}
    }
    @Test void outerRollbackRevertsPostHistoryAuditAndOutbox()throws Exception {
        var owner=actor();long id=publish(owner,"before rollback");
        assertThatThrownBy(()->tx.execute(status->{posts.edit(new CurrentUser(owner.id,Set.of("USER")),id,new CommunityPosts.Edit("must roll back",List.of(),0),"rollback-test");throw new IllegalStateException("test rollback");})).isInstanceOf(IllegalStateException.class);
        assertThat(db.queryForObject("SELECT content FROM community_posts WHERE id=?",String.class,id)).isEqualTo("before rollback");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM community_post_history WHERE post_id=?",Integer.class,id)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE target_type='COMMUNITY_POST' AND target_id=?",Integer.class,id)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM notification_outbox WHERE recipient_id=?",Integer.class,owner.id)).isEqualTo(1);
    }
    @Test void publicFiltersCapabilitiesAndInputBoundaries()throws Exception {
        var owner=actor();publish(owner,"filter-post");
        var page=call("GET","/api/v1/community/posts?topic=校园日常&sort=createdAt,asc",null,null,null,200);
        assertThat(page.get("total").asLong()).isPositive();
        call("GET","/api/v1/community/posts?size=51",null,null,null,400);
        call("GET","/api/v1/community/posts?sort=content,desc",null,null,null,400);
        var capabilities=call("GET","/api/v1/community/posts/capabilities",null,null,null,200);
        assertThat(capabilities.get("communityImages").asBoolean()).isFalse();
        assertThat(capabilities.get("referenceTypes").size()).isEqualTo(3);
        assertThat(capabilities.get("visibilities").get(0).asText()).isEqualTo("PUBLIC");
    }
    @Test void mediaReplacementReferenceValidationAndReadPolicy()throws Exception {
        when(mediaPort.available()).thenReturn(true);
        var owner=actor();var image=new HashMap<>(create("带图与救助关联"));image.put("mediaIds",List.of(123L));image.put("rescueEventId",7L);
        long id=call("POST","/api/v1/community/posts",image,owner.token,UUID.randomUUID().toString(),201).get("id").asLong();
        assertThat(mediaAccess.canRead(null,id,123L)).isTrue();
        var visibility=(com.campus.animal.support.api.MediaVisibilityPort)mediaAccess;
        assertThat(visibility.canReadPublic("COMMUNITY_POST",id)).isTrue();
        assertThat(visibility.canReadPublic("RESCUE_CLUE",id)).isFalse();assertThat(mediaAccess.canRead(null,id,124L)).isFalse();
        verify(mediaPort).replaceBindings(any(),eq(id),eq(List.of(123L)));
        call("PUT","/api/v1/community/posts/"+id,Map.of("content","更换图片并取消补充关联","topics",List.of(),"mediaIds",List.of(124L),"clearExtraReference",true,"version",0),owner.token,null,200);
        assertThat(mediaAccess.canRead(null,id,123L)).isFalse();assertThat(mediaAccess.canRead(null,id,124L)).isTrue();
        var current=call("GET","/api/v1/community/posts/"+id,null,null,null,200);
        assertThat(current.get("referenceType").asText()).isEqualTo("ANIMAL");
        var history=call("GET","/api/v1/community/posts/"+id+"/history",null,owner.token,null,200);
        assertThat(history.get("items").get(1).get("mediaIds").get(0).asLong()).isEqualTo(123L);
        assertThat(history.get("items").get(1).get("referenceType").asText()).isEqualTo("RESCUE");
        call("DELETE","/api/v1/community/posts/"+id+"?version=1",null,owner.token,null,200);
        assertThat(mediaAccess.canRead(null,id,124L)).isFalse();assertThat(visibility.canReadPublic("COMMUNITY_POST",id)).isFalse();verify(mediaPort).replaceBindings(any(),eq(id),eq(List.of()));
        var wrong=new HashMap<>(create("wrong"));wrong.put("animalId",999L);wrong.put("rescueEventId",7L);
        call("POST","/api/v1/community/posts",wrong,owner.token,UUID.randomUUID().toString(),400);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM community_posts WHERE author_id=?",Integer.class,owner.id)).isEqualTo(1);
    }
    @Test void mediaAdapterFailureRollsBackCommunityWriteAndIdempotency()throws Exception {
        when(mediaPort.available()).thenReturn(true);var owner=actor();
        doThrow(new com.campus.animal.support.web.BusinessException("MEDIA_NOT_READY","媒体不可用",org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY)).when(mediaPort).replaceBindings(any(),anyLong(),anyList());
        var image=new HashMap<>(create("rollback"));image.put("mediaIds",List.of(123L));
        call("POST","/api/v1/community/posts",image,owner.token,UUID.randomUUID().toString(),422);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM community_posts WHERE author_id=?",Integer.class,owner.id)).isZero();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE operator_id=?",Integer.class,owner.id)).isZero();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM notification_outbox WHERE recipient_id=?",Integer.class,owner.id)).isZero();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM idempotency_records WHERE user_id=?",Integer.class,owner.id)).isZero();
    }
    @Test void followsAreIdempotentAndFeedFiltersBeforePagination()throws Exception {
        var owner=actor();var other=actor();long id=publish(owner,"关注动物的动态");
        call("PUT","/api/v1/community/animal-follows/1000001",null,owner.token,null,200);
        call("PUT","/api/v1/community/animal-follows/1000001",null,owner.token,null,200);
        assertThat(call("GET","/api/v1/community/animal-follows",null,owner.token,null,200).get("total").asLong()).isEqualTo(1);
        assertThat(call("GET","/api/v1/community/posts?followedAnimals=true&size=1",null,owner.token,null,200).get("items").get(0).get("id").asLong()).isEqualTo(id);
        assertThat(call("GET","/api/v1/community/posts?followedAnimals=true",null,other.token,null,200).get("total").asLong()).isZero();
        call("GET","/api/v1/community/posts?followedAnimals=true",null,null,null,401);
        call("DELETE","/api/v1/community/animal-follows/1000001",null,owner.token,null,200);
        call("DELETE","/api/v1/community/animal-follows/1000001",null,owner.token,null,200);
        assertThat(call("GET","/api/v1/community/posts?followedAnimals=true",null,owner.token,null,200).get("total").asLong()).isZero();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE operator_id=? AND target_type='ANIMAL_FOLLOW'",Integer.class,owner.id)).isEqualTo(2);
    }
    @Test void contentPolicyRejectsWithoutPartialPublication()throws Exception {
        var owner=actor();
        doThrow(new com.campus.animal.support.web.BusinessException("CONTENT_REVIEW_REQUIRED","请修改内容",org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY)).when(contentPolicy).requirePublishable(any(),anyString(),anyList());
        call("POST","/api/v1/community/posts",create("需修改"),owner.token,UUID.randomUUID().toString(),422);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM community_posts WHERE author_id=?",Integer.class,owner.id)).isZero();
    }
    @Test void referenceOptionsAndForbiddenReferencesFailClosed()throws Exception {
        var owner=actor();call("GET","/api/v1/community/reference-options?type=ANIMAL",null,null,null,401);
        assertThat(call("GET","/api/v1/community/reference-options?type=ANIMAL",null,owner.token,null,200).get("items").get(0).get("label").asText()).isEqualTo("公开测试对象");
        call("GET","/api/v1/community/reference-options?type=INVALID",null,owner.token,null,400);
        call("GET","/api/v1/community/reference-options?type=ANIMAL&size=21",null,owner.token,null,400);
        when(referencePort.requirePublicReference(any(),eq("ANIMAL"),eq(999L))).thenThrow(new com.campus.animal.support.web.BusinessException("REFERENCE_FORBIDDEN","不可公开引用",org.springframework.http.HttpStatus.FORBIDDEN));
        var invalid=new HashMap<>(create("forbidden"));invalid.put("animalId",999L);
        call("POST","/api/v1/community/posts",invalid,owner.token,UUID.randomUUID().toString(),403);
        call("PUT","/api/v1/community/animal-follows/999",null,owner.token,null,403);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM animal_follows WHERE user_id=?",Integer.class,owner.id)).isZero();
    }
}
