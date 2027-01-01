package com.campus.animal;
import com.campus.animal.support.infrastructure.TransactionSupport;
import com.campus.animal.rescue.domain.*;
import com.fasterxml.jackson.databind.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.web.servlet.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
@SpringBootTest(properties={
 "spring.datasource.url=${CAMPUS_TEST_DB_URL:jdbc:tc:mysql:8.4:///campus_test}",
 "spring.datasource.username=${CAMPUS_TEST_DB_USER:test}","spring.datasource.password=${CAMPUS_TEST_DB_PASSWORD:test}",
 "RESCUE_PRIVATE_KEY=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="})
@AutoConfigureMockMvc
class RescueIntegrationTests {
 @Autowired MockMvc mvc; @Autowired ObjectMapper json; @Autowired JdbcTemplate db;
 @MockitoSpyBean TransactionSupport transactions;
 record Actor(long id,String token) {}
 long area;
 @BeforeEach void seed() { area=new java.security.SecureRandom().nextLong(1,1L<<53); db.update("INSERT INTO activity_areas(id,public_name) VALUES(?,'救助测试区域')",area); }
 @AfterEach void cleanup() {
  TransactionSupport target=AopTestUtils.getUltimateTargetObject(transactions); reset(target);
  db.update("DELETE FROM rescue_cases");db.update("DELETE FROM rescue_assessments");db.update("DELETE FROM rescue_clues");
  db.update("DELETE FROM media_bindings WHERE target_type='RESCUE_CLUE'");
 }
 MvcResult call(String method,String path,Object body,Actor actor,String key) throws Exception {
  var request=method.equals("POST")?post("/api/v1"+path):get("/api/v1"+path);
  request.header("X-Request-Id","rescue-test").with(r->{r.setRemoteAddr(UUID.randomUUID().toString());return r;});
  if(actor!=null) request.header("Authorization","Bearer "+actor.token()); if(key!=null)request.header("Idempotency-Key",key);
  if(body!=null)request.contentType("application/json").content(json.writeValueAsBytes(body));
  return mvc.perform(request).andReturn();
 }
 JsonNode response(MvcResult result,int status) throws Exception {
  assertThat(result.getResponse().getStatus()).as(result.getResponse().getContentAsString()+" "+result.getResolvedException()).isEqualTo(status);
  var value=json.readTree(result.getResponse().getContentAsByteArray());
  if(status>=400) { assertThat(value.path("code").asText()).isNotBlank();assertThat(value.path("requestId").asText()).isEqualTo("rescue-test"); } return value;
 }
 Actor actor(String role) throws Exception {
  var body=Map.of("username","r"+UUID.randomUUID().toString().replace("-",""),"password","rescue-test-password","nickname","测试");
  long id=response(call("POST","/auth/register",body,null,null),201).path("id").asLong();
  if(!role.equals("USER"))db.update("INSERT INTO user_roles(user_id,role_id) SELECT ?,id FROM roles WHERE code=?",id,role);
  return new Actor(id,response(call("POST","/auth/login",body,null,null),200).path("accessToken").asText());
 }
 Map<String,Object> submission() { return new HashMap<>(Map.of("areaId",area,"summary","测试现场情况","preciseLocation","private-location-canary","contact","private-contact-canary","mediaIds",List.of())); }
 long submit(Actor user) throws Exception { return response(call("POST","/rescue-clues",submission(),user,UUID.randomUUID().toString()),201).path("id").asLong(); }
 void verify(long id,Actor reviewer) throws Exception { response(call("POST","/rescue-clues/"+id+"/verify",Map.of("decision","VALID","reason","已到现场确认","version",0),reviewer,null),200); }
 void assess(long id,Actor reviewer) throws Exception { response(call("POST","/rescue-clues/"+id+"/assess",Map.of("urgency","HIGH","facts","现场事实","measures","寻求专业协助","version",1),reviewer,null),200); }
 Map<String,Object> newAnimal() { return Map.of("species","CAT","appearance","白色短毛","version",2); }
 @Test void submissionIsIdempotentAndPrivateFieldsAreEncryptedAndScoped() throws Exception {
  var user=actor("USER");var other=actor("USER");String key=UUID.randomUUID().toString();
  long id=response(call("POST","/rescue-clues",submission(),user,key),201).path("id").asLong();
  assertThat(response(call("POST","/rescue-clues",submission(),user,key),201).path("id").asLong()).isEqualTo(id);
  var changed=submission();changed.put("summary","不同内容");response(call("POST","/rescue-clues",changed,user,key),409);
  assertThat(db.queryForObject("SELECT private_data FROM rescue_clues WHERE id=?",String.class,id)).startsWith("v1:").doesNotContain("canary");
  assertThat(response(call("GET","/rescue-clues/"+id,null,user,null),200).path("privateDetails").path("contact").asText()).isEqualTo("private-contact-canary");
  response(call("GET","/rescue-clues/"+id,null,other,null),404);
  assertThat(response(call("GET","/rescue-clues",null,other,null),200).path("total").asInt()).isZero();
  response(call("GET","/rescue-clues?view=VERIFICATION",null,user,null),403);
  response(call("POST","/rescue-clues",submission(),null,key),401);
  response(call("POST","/rescue-clues",submission(),user,null),400);
 }
 @Test void allVerificationOutcomesAndStaleVersionsAreEnforced() throws Exception {
  var user=actor("USER");var v=actor("VOLUNTEER");
  for(var decision:RescueClue.Decision.values()) {
   long id=submit(user);var body=Map.of("decision",decision.name(),"reason","现场依据","version",0);
   response(call("POST","/rescue-clues/"+id+"/verify",body,user,null),403);
   response(call("POST","/rescue-clues/"+id+"/verify",body,v,null),200);
   response(call("POST","/rescue-clues/"+id+"/verify",body,v,null),409);
   if(decision!=RescueClue.Decision.VALID) response(call("POST","/rescue-clues/"+id+"/assess",Map.of("version",1,"urgency","LOW","facts","事实","measures","措施"),v,null),409);
  }
 }
 @Test void qualifiedOwnerAssessesAndPublicEventNeverContainsPrivateFields() throws Exception {
  var user=actor("USER");var v=actor("VOLUNTEER");var other=actor("VOLUNTEER");long id=submit(user);verify(id,v);
  var input=Map.of("urgency","HIGH","facts","事实","measures","措施","version",1);
  response(call("POST","/rescue-clues/"+id+"/assess",input,user,null),403);
  response(call("POST","/rescue-clues/"+id+"/assess",input,other,null),403);assess(id,v);
  long caseId=response(call("POST","/rescue-clues/"+id+"/convert-to-case",newAnimal(),v,null),201).path("id").asLong();
  var pub=response(call("GET","/rescue-cases/"+caseId,null,null,null),200);
  assertThat(pub.toString()).doesNotContain("canary","privateDetails","sourceClue","contact","facts","mediaIds");
  assertThat(pub.path("status").asText()).isEqualTo("PENDING_DISPATCH");
  assertThat(response(call("GET","/rescue-cases/"+caseId,null,v,null),200).path("sourceClue").path("privateDetails").path("contact").asText()).contains("canary");
  assertThat(response(call("GET","/rescue-cases/"+caseId,null,other,null),200).has("sourceClue")).isFalse();
  assertThat(response(call("GET","/rescue-cases?status=PENDING_DISPATCH",null,null,null),200).path("total").asInt()).isEqualTo(1);
  response(call("GET","/rescue-cases?size=101",null,null,null),400);response(call("GET","/rescue-cases?status=INVALID",null,null,null),400);
 }
 @Test void concurrentConversionProducesOneEvent() throws Exception {
  var user=actor("USER");var v=actor("VOLUNTEER");long id=submit(user);verify(id,v);assess(id,v);
  var pool=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);
  try {
   Callable<Integer> task=()->{start.await();return call("POST","/rescue-clues/"+id+"/convert-to-case",newAnimal(),v,null).getResponse().getStatus();};
   var a=pool.submit(task);var b=pool.submit(task);start.countDown();
   assertThat(List.of(a.get(20,TimeUnit.SECONDS),b.get(20,TimeUnit.SECONDS))).containsExactlyInAnyOrder(201,409);
  } finally {pool.shutdownNow();}
  assertThat(db.queryForObject("SELECT COUNT(*) FROM rescue_cases WHERE clue_id=?",Integer.class,id)).isEqualTo(1);
 }
 @Test void auditFailureRollsBackNewAnimalEventAndClueState() throws Exception {
  var user=actor("USER");var v=actor("VOLUNTEER");long id=submit(user);verify(id,v);assess(id,v);
  TransactionSupport target=AopTestUtils.getUltimateTargetObject(transactions);
  doThrow(new IllegalStateException("injected")).when(target).record(argThat(a->a.action().equals("CREATE_RESCUE_CASE")));
  response(call("POST","/rescue-clues/"+id+"/convert-to-case",newAnimal(),v,null),500);
  assertThat(db.queryForObject("SELECT COUNT(*) FROM rescue_cases WHERE clue_id=?",Integer.class,id)).isZero();
  assertThat(db.queryForObject("SELECT COUNT(*) FROM animals WHERE area_id=?",Integer.class,area)).isZero();
  assertThat(db.queryForObject("SELECT status FROM rescue_clues WHERE id=?",String.class,id)).isEqualTo("ASSESSED");
  reset(target);response(call("POST","/rescue-clues/"+id+"/convert-to-case",newAnimal(),v,null),201);
 }
 @Test void realMediaBindingRejectsWrongOwnerAndUnsafeReferencesAtomically() throws Exception {
  var user=actor("USER");var other=actor("USER");long media=new java.security.SecureRandom().nextLong(1,1L<<53);
  db.update("INSERT INTO media_files(id,owner_id,purpose,object_key,mime_type,size_bytes,status) VALUES(?,?,'RESCUE_CLUE',?,'image/png',20,'READY')",media,user.id(),"test-rescue-"+media);
  var input=submission();input.put("mediaIds",List.of(media));String key=UUID.randomUUID().toString();
  response(call("POST","/rescue-clues",input,other,key),403);
  assertThat(db.queryForObject("SELECT COUNT(*) FROM rescue_clues WHERE reporter_id=?",Integer.class,other.id())).isZero();
  long id=response(call("POST","/rescue-clues",input,user,key),201).path("id").asLong();
  assertThat(db.queryForObject("SELECT target_id FROM media_bindings WHERE media_id=?",Long.class,media)).isEqualTo(id);
  var v=actor("VOLUNTEER");verify(id,v);assess(id,v);db.update("UPDATE media_files SET status='QUARANTINED' WHERE id=?",media);
  response(call("POST","/rescue-clues/"+id+"/convert-to-case",newAnimal(),v,null),422);
  assertThat(db.queryForObject("SELECT COUNT(*) FROM rescue_cases WHERE clue_id=?",Integer.class,id)).isZero();
 }
 @Test void existingCaseContractChecksAnimalAvailabilityAndRole() throws Exception {
  var user=actor("USER");var v=actor("VOLUNTEER");long id=submit(user);verify(id,v);assess(id,v);
  long caseId=response(call("POST","/rescue-clues/"+id+"/convert-to-case",newAnimal(),v,null),201).path("id").asLong();
  long animal=db.queryForObject("SELECT animal_id FROM rescue_cases WHERE id=?",Long.class,caseId);
  var body=Map.of("animalId",animal,"urgency","LOW","summary","现场已核实");String key=UUID.randomUUID().toString();
  response(call("POST","/rescue-cases",body,user,key),403);
  long direct=response(call("POST","/rescue-cases",body,v,key),201).path("id").asLong();
  assertThat(response(call("POST","/rescue-cases",body,v,key),201).path("id").asLong()).isEqualTo(direct);
  db.update("UPDATE animals SET status='ARCHIVED' WHERE id=?",animal);
  response(call("POST","/rescue-cases",body,v,UUID.randomUUID().toString()),422);
 }
 @Test void conversionLinksOnlyAnAvailableAnimalAndDoesNotCreateAnother() throws Exception {
  var user=actor("USER");var v=actor("VOLUNTEER");long first=submit(user);verify(first,v);assess(first,v);
  long firstCase=response(call("POST","/rescue-clues/"+first+"/convert-to-case",newAnimal(),v,null),201).path("id").asLong();
  long animal=db.queryForObject("SELECT animal_id FROM rescue_cases WHERE id=?",Long.class,firstCase);
  long second=submit(user);verify(second,v);assess(second,v);String path="/rescue-clues/"+second+"/convert-to-case";
  response(call("POST",path,Map.of("version",2),v,null),422);
  response(call("POST",path,Map.of("animalId",animal,"species","CAT","version",2),v,null),422);
  response(call("POST",path,Map.of("animalId",animal,"version",2),user,null),403);
  db.update("UPDATE animals SET status='ARCHIVED' WHERE id=?",animal);
  response(call("POST",path,Map.of("animalId",animal,"version",2),v,null),422);
  db.update("UPDATE animals SET status='RESCUING' WHERE id=?",animal);
  long linked=response(call("POST",path,Map.of("animalId",animal,"version",2),v,null),201).path("id").asLong();
  assertThat(db.queryForObject("SELECT animal_id FROM rescue_cases WHERE id=?",Long.class,linked)).isEqualTo(animal);
  assertThat(db.queryForObject("SELECT COUNT(*) FROM animals WHERE area_id=?",Integer.class,area)).isEqualTo(1);
 }
 @Test void outboxFailureRollsBackAuditAnimalAndEvent() throws Exception {
  var user=actor("USER");var v=actor("VOLUNTEER");long id=submit(user);verify(id,v);assess(id,v);
  int audits=db.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE operator_id=?",Integer.class,v.id());
  int events=db.queryForObject("SELECT COUNT(*) FROM notification_outbox",Integer.class);
  TransactionSupport target=AopTestUtils.getUltimateTargetObject(transactions);
  doThrow(new IllegalStateException("injected outbox failure")).when(target).append(argThat(e->e.eventType().equals("rescue.create_rescue_case.v1")));
  response(call("POST","/rescue-clues/"+id+"/convert-to-case",newAnimal(),v,null),500);
  assertThat(db.queryForObject("SELECT COUNT(*) FROM rescue_cases WHERE clue_id=?",Integer.class,id)).isZero();
  assertThat(db.queryForObject("SELECT COUNT(*) FROM animals WHERE area_id=?",Integer.class,area)).isZero();
  assertThat(db.queryForObject("SELECT status FROM rescue_clues WHERE id=?",String.class,id)).isEqualTo("ASSESSED");
  assertThat(db.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE operator_id=?",Integer.class,v.id())).isEqualTo(audits);
  assertThat(db.queryForObject("SELECT COUNT(*) FROM notification_outbox",Integer.class)).isEqualTo(events);
 }
 @Test void eventStatusMatrixDoesNotAllowSkippingToTerminalOrLeavingCancelled() {
  assertThat(RescueCaseStatus.PENDING_DISPATCH.canTransitionTo(RescueCaseStatus.RESOLVED)).isFalse();
  assertThat(RescueCaseStatus.RESOLVED.canTransitionTo(RescueCaseStatus.REOPENED)).isTrue();
  for(var state:RescueCaseStatus.values())assertThat(RescueCaseStatus.CANCELLED.canTransitionTo(state)).isFalse();
 }
}
