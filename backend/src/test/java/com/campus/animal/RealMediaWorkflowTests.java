package com.campus.animal;
import com.fasterxml.jackson.databind.*;
import java.util.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.assertj.core.api.Assertions.*;
@SpringBootTest(properties={
 "spring.datasource.url=${CAMPUS_TEST_DB_URL:jdbc:tc:mysql:8.4:///campus_test}",
 "spring.datasource.username=${CAMPUS_TEST_DB_USER:test}","spring.datasource.password=${CAMPUS_TEST_DB_PASSWORD:test}"})
@AutoConfigureMockMvc
class RealMediaWorkflowTests {
 private static GenericContainer<?> minio;
 private static GenericContainer<?> newContainer() { return new GenericContainer<>("dappros/minio:RELEASE.2025-09-07T16-13-09Z")
  .withEnv("MINIO_ROOT_USER","campus-test").withEnv("MINIO_ROOT_PASSWORD","local-test-password")
  .withCommand("server /data").withExposedPorts(9000).waitingFor(Wait.forHttp("/minio/health/ready").forPort(9000)); }
 @DynamicPropertySource static void storage(DynamicPropertyRegistry p) {
  String endpoint=System.getenv("CAMPUS_TEST_MINIO_ENDPOINT");
  if(endpoint==null || endpoint.isBlank()) {
   minio=newContainer(); minio.start(); endpoint="http://"+minio.getHost()+":"+minio.getMappedPort(9000);
  }
  final String address=endpoint;
  p.add("media.endpoint",()->address);
  p.add("media.access-key",()->System.getenv().getOrDefault("CAMPUS_TEST_MINIO_USER","campus-test"));
  p.add("media.secret-key",()->System.getenv().getOrDefault("CAMPUS_TEST_MINIO_PASSWORD","local-test-password"));
  String bucket="ready-issues-test-"+UUID.randomUUID();
  p.add("media.bucket",()->bucket);
 }
 @AfterAll static void stopContainer() { if(minio!=null)minio.stop(); }
 @Autowired MockMvc mvc; @Autowired ObjectMapper json; @Autowired JdbcTemplate db;
 record Actor(long id,String token) {}
 MvcResult call(String method,String path,Object body,Actor actor,String key) throws Exception {
  var request=method.equals("POST")?post("/api/v1"+path):get("/api/v1"+path);
  request.header("X-Request-Id","rescue-test").with(r->{r.setRemoteAddr(UUID.randomUUID().toString());return r;});
  if(actor!=null) request.header("Authorization","Bearer "+actor.token()); if(key!=null)request.header("Idempotency-Key",key);
  if(body!=null)request.contentType("application/json").content(json.writeValueAsBytes(body));
  return mvc.perform(request).andReturn();
 }
 JsonNode response(MvcResult result,int status) throws Exception {
  assertThat(result.getResponse().getStatus()).as(result.getResponse().getContentAsString()).isEqualTo(status);
  var value=json.readTree(result.getResponse().getContentAsByteArray());
  if(status>=400) { assertThat(value.path("code").asText()).isNotBlank();assertThat(value.path("requestId").asText()).isEqualTo("rescue-test"); } return value;
 }
 Actor actor(String role) throws Exception {
  var body=Map.of("username","r"+UUID.randomUUID().toString().replace("-",""),"password","rescue-test-password","nickname","测试");
  long id=response(call("POST","/auth/register",body,null,null),201).path("id").asLong();
  if(!role.equals("USER"))db.update("INSERT INTO user_roles(user_id,role_id) SELECT ?,id FROM roles WHERE code=?",id,role);
  return new Actor(id,response(call("POST","/auth/login",body,null,null),200).path("accessToken").asText());
 }

 @Test void realUploadBindingReviewerReadAndPublicApprovalFlow() throws Exception {
  var owner=actor("USER");var v=actor("VOLUNTEER");var stranger=actor("USER");var admin=actor("ADMIN");
  long area=new java.security.SecureRandom().nextLong(1,1L<<53);db.update("INSERT INTO activity_areas(id,public_name) VALUES(?,'真实媒体测试区域')",area);
  long mediaId=upload(owner,"ANIMAL_CLUE");
  var input=Map.of("areaId",area,"appearance","真实上传线索","foundAt","2026-01-01T00:00:00Z","mediaIds",List.of(mediaId));
  String key=UUID.randomUUID().toString();
  long clue=response(call("POST","/animal-clues",input,owner,key),201).path("id").asLong();
  assertThat(response(call("POST","/animal-clues",input,owner,key),201).path("id").asLong()).isEqualTo(clue);
  response(call("GET","/media/"+mediaId,null,stranger,null),404);response(call("GET","/media/"+mediaId,null,null,null),404);
  assertThat(call("GET","/media/"+mediaId,null,v,null).getResponse().getStatus()).isEqualTo(200);
  response(call("POST","/animal-clues/"+clue+"/review",Map.of("decision","RECOMMEND_CREATE_ANIMAL","version",0),v,null),200);
  response(call("POST","/admin/animal-clues/"+clue+"/approve",Map.of("decision","APPROVE_CREATE_ANIMAL","species","CAT","version",1),admin,null),200);
  var bytes=call("GET","/media/"+mediaId,null,null,null).getResponse();assertThat(bytes.getStatus()).isEqualTo(200);
  assertThat(ImageIO.read(new java.io.ByteArrayInputStream(bytes.getContentAsByteArray()))).isNotNull();
 }
 @Test void rescuePhotosRemainPrivateAfterConversion() throws Exception {
  var owner=actor("USER");var v=actor("VOLUNTEER");long mediaId=upload(owner,"RESCUE_CLUE");
  long area=new java.security.SecureRandom().nextLong(1,1L<<53);db.update("INSERT INTO activity_areas(id,public_name) VALUES(?,'真实救助区域')",area);
  long clue=response(call("POST","/rescue-clues",Map.of("areaId",area,"summary","现场情况","mediaIds",List.of(mediaId)),owner,UUID.randomUUID().toString()),201).path("id").asLong();
  try {
   assertThat(call("GET","/media/"+mediaId,null,v,null).getResponse().getStatus()).isEqualTo(200);
   response(call("POST","/rescue-clues/"+clue+"/verify",Map.of("decision","VALID","reason","已现场确认","version",0),v,null),200);
   response(call("POST","/rescue-clues/"+clue+"/assess",Map.of("urgency","HIGH","facts","现场事实","measures","专业协助","version",1),v,null),200);
   long caseId=response(call("POST","/rescue-clues/"+clue+"/convert-to-case",Map.of("species","CAT","appearance","白猫","version",2),v,null),201).path("id").asLong();
   response(call("GET","/rescue-cases/"+caseId,null,null,null),200);response(call("GET","/media/"+mediaId,null,null,null),404);
  } finally {db.update("DELETE FROM rescue_cases WHERE clue_id=?",clue);db.update("DELETE FROM rescue_assessments WHERE clue_id=?",clue);db.update("DELETE FROM rescue_clues WHERE id=?",clue);}
 }
 long upload(Actor owner,String purpose) throws Exception {
  var out=new ByteArrayOutputStream();ImageIO.write(new BufferedImage(3,3,BufferedImage.TYPE_INT_RGB),"png",out);
  return response(mvc.perform(multipart("/api/v1/media").file(new MockMultipartFile("file","scene.png","image/png",out.toByteArray()))
   .param("purpose",purpose).header("Authorization","Bearer "+owner.token()).header("X-Request-Id","rescue-test")).andReturn(),201).path("id").asLong();
 }
}
