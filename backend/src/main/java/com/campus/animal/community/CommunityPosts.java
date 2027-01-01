package com.campus.animal.community;

import com.campus.animal.auth.api.UserAccessPort;
import com.campus.animal.community.api.*;
import com.campus.animal.support.api.*;
import com.campus.animal.support.web.BusinessException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CommunityPosts {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final AuditPort audit;
    private final OutboxPort outbox;
    private final IdempotencyPort idempotency;
    private final UserAccessPort accounts;
    private final CommunityReferences references;
    private final ObjectProvider<CommunityWritePolicy> policies;
    private final ObjectProvider<CommunityContentPolicy> contentPolicies;
    private final ObjectProvider<CommunityMediaPort> media;
    private final CommunityRateLimiter limiter;
    private final SecureRandom random = new SecureRandom();

    public CommunityPosts(JdbcTemplate db, ObjectMapper json, AuditPort audit, OutboxPort outbox,
            IdempotencyPort idempotency, UserAccessPort accounts, CommunityReferences references,
            ObjectProvider<CommunityWritePolicy> policies, ObjectProvider<CommunityContentPolicy> contentPolicies, ObjectProvider<CommunityMediaPort> media,
            CommunityRateLimiter limiter) {
        this.db=db; this.json=json; this.audit=audit; this.outbox=outbox; this.idempotency=idempotency;
        this.accounts=accounts; this.references=references; this.policies=policies; this.media=media; this.contentPolicies=contentPolicies; this.limiter=limiter;
    }

    public record Create(String postType, String content, List<String> topics, List<Long> mediaIds,
            String visibility, Long animalId, Long rescueEventId, Long adoptionRelationId) {}
    public record Edit(String content, List<String> topics, Integer version, List<Long> mediaIds,
            Long animalId, Long rescueEventId, Long adoptionRelationId, Boolean clearExtraReference) {
        public Edit(String content, List<String> topics, Integer version) {
            this(content,topics,version,null,null,null,null,false);
        }
    }
    public record Version(Integer version) {}
    public record Ref(long id) {}
    public record Result(long id, String status, int version) {}
    public record Post(long id, long authorId, String postType, String content, List<String> topics,
            List<Long> mediaIds, Long animalId, String referenceType, Long referenceId, String visibility,
            String status, int version, Instant createdAt, Instant updatedAt) {}
    public record Page<T>(List<T> items, int page, int size, long total) {}
    public record History(String action, String content, List<String> topics, List<Long> mediaIds, Long animalId,
            String referenceType, Long referenceId, String status, int version, Instant createdAt) {}
    public record Capabilities(boolean publicText, boolean communityImages, List<String> referenceTypes,
            List<String> visibilities, boolean adoptionDiary, int maxContentLength, int publishPerMinute) {}

    public Capabilities capabilities() {
        var types=references.availableTypes();
        // Original OpenAPI requires animalId. Do not offer unlinked publishing when B's port is missing.
        return new Capabilities(types.contains("ANIMAL"), media.getIfAvailable()!=null && media.getObject().available(),
                types, List.of("PUBLIC"), false, 5000, limiter.limit());
    }

    public Page<Post> list(CurrentUser actor, String view, String topic, String referenceType, Long referenceId,
            int page, int size, String sort, boolean followedAnimals) {
        validatePage(page,size,sort);
        if (!Set.of("PUBLIC","MINE").contains(view)) throw invalid("查询视图无效");
        if (view.equals("MINE") || followedAnimals) requireActor(actor);
        if (topic==null) topic="";
        if (topic.length()>24) throw invalid("话题过长");
        if ((referenceType==null)!=(referenceId==null)) throw invalid("关联筛选须同时包含类型和编号");
        if (referenceType!=null && (!Set.of("ANIMAL","RESCUE","ADOPTION").contains(referenceType) || referenceId<=0)) throw invalid("关联筛选无效");
        var values=new ArrayList<Object>();
        String filter=" WHERE visibility='PUBLIC'";
        if (view.equals("MINE")) { filter+=" AND author_id=?"; values.add(actor.userId()); }
        else filter+=" AND status='VISIBLE'";
        if (followedAnimals) {
            filter+=" AND EXISTS (SELECT 1 FROM animal_follows f WHERE f.user_id=? AND f.animal_id=community_posts.animal_id)";
            values.add(actor.userId());
        }
        if (!topic.isBlank()) { filter+=" AND JSON_CONTAINS(topics,JSON_QUOTE(?))"; values.add(topic); }
        if (referenceType!=null) { filter+=" AND reference_type=? AND reference_id=?"; values.add(referenceType); values.add(referenceId); }
        long total=db.queryForObject("SELECT COUNT(*) FROM community_posts"+filter,Long.class,values.toArray());
        String order=sort.endsWith(",asc") ? "ASC" : "DESC";
        values.add(size); values.add((long)page*size);
        var items=db.query("SELECT * FROM community_posts"+filter+" ORDER BY created_at "+order+",id "+order+" LIMIT ? OFFSET ?",this::row,values.toArray());
        return new Page<>(items,page,size,total);
    }

    public Post get(long id) {
        var rows=db.query("SELECT * FROM community_posts WHERE id=? AND visibility='PUBLIC' AND status='VISIBLE'",this::row,id);
        if (rows.isEmpty()) throw missing();
        return rows.get(0);
    }

    public Page<History> history(CurrentUser actor,long id,int page,int size) {
        validatePage(page,size,"createdAt,asc");
        requireActor(actor);
        var owner=db.queryForList("SELECT author_id FROM community_posts WHERE id=?",Long.class,id);
        if (owner.isEmpty() || owner.get(0)!=actor.userId()) throw missing();
        long total=db.queryForObject("SELECT COUNT(*) FROM community_post_history WHERE post_id=?",Long.class,id);
        var items=db.query("SELECT * FROM community_post_history WHERE post_id=? ORDER BY resulting_version DESC LIMIT ? OFFSET ?",
                (rs,n)->new History(rs.getString("action"),rs.getString("content"),strings(rs.getString("topics")),rs.getString("media_ids")==null?List.of():longs(rs.getString("media_ids")),(Long)rs.getObject("animal_id"),rs.getString("reference_type"),(Long)rs.getObject("reference_id"),rs.getString("status"),rs.getInt("resulting_version"),rs.getTimestamp("created_at").toInstant()),id,size,(long)page*size);
        return new Page<>(items,page,size,total);
    }

    @Transactional
    public Ref create(CurrentUser actor,Create cmd,String key,String trace) {
        requireActor(actor); validateCreate(cmd);
        if (key==null || key.isBlank() || key.length()<8 || key.length()>80) throw invalid("幂等键长度必须为8至80");
        var ctx=new IdempotencyPort.IdempotencyContext(actor.userId(),"POST /api/v1/community/posts",key,
                digest(cmd),Duration.ofDays(1),Ref.class,201);
        return idempotency.execute(ctx,()->{
            requireWritable(actor); limiter.check(actor.userId());
            var reference=resolveReference(actor,cmd.animalId(),cmd.rescueEventId(),cmd.adoptionRelationId());
            long id=nextId(); Instant now=Instant.now();
            List<Long> mediaIds=validateMedia(cmd.mediaIds()==null?List.of():cmd.mediaIds());
            contentPolicies.orderedStream().forEach(policy -> policy.requirePublishable(actor,cmd.content().strip(),mediaIds));
            if(!mediaIds.isEmpty()) requireMedia();
            db.update("INSERT INTO community_posts(id,author_id,post_type,content,topics,media_ids,animal_id,reference_type,reference_id,visibility,status,created_at,updated_at) VALUES(?,?,?,?,?,?,?,?,?,?,'VISIBLE',?,?)",
                    id,actor.userId(),"UPDATE",cmd.content().strip(),encode(topics(cmd.topics())),encode(mediaIds),cmd.animalId(),reference.type(),reference.id(),"PUBLIC",Timestamp.from(now),Timestamp.from(now));
            if(!mediaIds.isEmpty()) requireMedia().replaceBindings(actor,id,mediaIds);
            record(actor,id,"CREATE",cmd.content().strip(),topics(cmd.topics()),mediaIds,cmd.animalId(),reference.type(),reference.id(),"VISIBLE",0,trace,now);
            return new Ref(id);
        });
    }

    @Transactional
    public Result edit(CurrentUser actor,long id,Edit cmd,String trace) {
        requireActor(actor); requireWritable(actor);
        if(cmd==null) throw invalid("缺少修改内容");
        validateContent(cmd.content()); List<String> tags=topics(cmd.topics()); validateVersion(cmd.version());
        Post before=lockOwned(actor,id);
        if(before.version()!=cmd.version() || !before.status().equals("VISIBLE")) throw conflict();
        Long animalId=cmd.animalId()==null?before.animalId():cmd.animalId();
        Long rescueId=cmd.rescueEventId(), adoptionId=cmd.adoptionRelationId();
        if(Boolean.TRUE.equals(cmd.clearExtraReference()) && (rescueId!=null || adoptionId!=null)) throw invalid("取消关联不能同时指定新关联");
        if(rescueId==null && adoptionId==null && !Boolean.TRUE.equals(cmd.clearExtraReference())) {
            if("RESCUE".equals(before.referenceType())) rescueId=before.referenceId();
            if("ADOPTION".equals(before.referenceType())) adoptionId=before.referenceId();
        }
        var reference=resolveReference(actor,animalId,rescueId,adoptionId);
        List<Long> mediaIds=cmd.mediaIds()==null?before.mediaIds():validateMedia(cmd.mediaIds());
        contentPolicies.orderedStream().forEach(policy -> policy.requirePublishable(actor,cmd.content().strip(),mediaIds));
        boolean changed=!mediaIds.equals(before.mediaIds());
        if(changed) requireMedia().replaceBindings(actor,id,mediaIds);
        Instant now=Instant.now();
        if(db.update("UPDATE community_posts SET content=?,topics=?,media_ids=?,animal_id=?,reference_type=?,reference_id=?,version=version+1,updated_at=? WHERE id=? AND version=? AND status='VISIBLE'",
                cmd.content().strip(),encode(tags),encode(mediaIds),animalId,reference.type(),reference.id(),Timestamp.from(now),id,cmd.version())!=1) throw conflict();
        record(actor,id,"EDIT",cmd.content().strip(),tags,mediaIds,animalId,reference.type(),reference.id(),"VISIBLE",cmd.version()+1,trace,now);
        return new Result(id,"VISIBLE",cmd.version()+1);
    }

    @Transactional
    public Result delete(CurrentUser actor,long id,Integer version,String trace) {
        requireActor(actor); validateVersion(version);
        Post before=lockOwned(actor,id);
        if(before.version()!=version || !before.status().equals("VISIBLE")) throw conflict();
        if(!before.mediaIds().isEmpty()) requireMedia().replaceBindings(actor,id,List.of());
        Instant now=Instant.now();
        if(db.update("UPDATE community_posts SET status='DELETED',version=version+1,updated_at=? WHERE id=? AND version=? AND status='VISIBLE'",Timestamp.from(now),id,version)!=1) throw conflict();
        record(actor,id,"DELETE",before.content(),before.topics(),before.mediaIds(),before.animalId(),before.referenceType(),before.referenceId(),"DELETED",version+1,trace,now);
        return new Result(id,"DELETED",version+1);
    }

    private Post lockOwned(CurrentUser actor,long id) {
        var rows=db.query("SELECT * FROM community_posts WHERE id=? FOR UPDATE",this::row,id);
        if(rows.isEmpty()) throw missing();
        if(rows.get(0).authorId()!=actor.userId()) throw new BusinessException("FORBIDDEN","只能修改或删除本人的动态",HttpStatus.FORBIDDEN);
        return rows.get(0);
    }
    private void validateCreate(Create cmd) {
        if(cmd==null) throw invalid("缺少发布内容");
        if(cmd.postType()==null || !Set.of("UPDATE","ADOPTION_DIARY").contains(cmd.postType())) throw invalid("动态类型无效");
        if(!"UPDATE".equals(cmd.postType())) throw unavailable("DIARY_NOT_READY","领养日记需等待有效领养关系接口接入");
        if(cmd.visibility()!=null && !Set.of("PUBLIC","RELATED_VOLUNTEERS","ADMINS_ONLY").contains(cmd.visibility())) throw invalid("可见范围无效");
        if(cmd.visibility()!=null && !"PUBLIC".equals(cmd.visibility())) throw unavailable("VISIBILITY_NOT_READY","受限可见范围尚未接通");
        validateContent(cmd.content()); topics(cmd.topics());
        if(cmd.animalId()==null || cmd.animalId()<=0) throw invalid("请选择关联动物");
        if(cmd.rescueEventId()!=null && cmd.adoptionRelationId()!=null) throw invalid("只能补充关联一个救助或领养记录");
        validateMedia(cmd.mediaIds()==null?List.of():cmd.mediaIds());
    }
    private CommunityReferencePort.Reference resolveReference(CurrentUser actor,Long animalId,Long rescueId,Long adoptionId) {
        if(animalId==null || animalId<=0) throw invalid("请选择关联动物");
        if(rescueId!=null && adoptionId!=null) throw invalid("只能补充关联一个救助或领养记录");
        var animal=references.require(actor,"ANIMAL",animalId);
        var linked=rescueId!=null?references.require(actor,"RESCUE",rescueId):adoptionId!=null?references.require(actor,"ADOPTION",adoptionId):animal;
        if(linked.animalId()!=animalId) throw new BusinessException("REFERENCE_ANIMAL_MISMATCH","关联记录不属于所选动物",HttpStatus.BAD_REQUEST);
        return linked;
    }
    private List<Long> validateMedia(List<Long> ids) {
        if(ids.size()>9 || ids.stream().anyMatch(id->id==null||id<=0) || new HashSet<>(ids).size()!=ids.size()) throw invalid("图片编号无效或重复");
        return List.copyOf(ids);
    }
    private CommunityMediaPort requireMedia() {
        var adapter=media.getIfAvailable();
        if(adapter==null || !adapter.available()) throw unavailable("COMMUNITY_MEDIA_UNAVAILABLE","社区图片绑定尚未接通");
        return adapter;
    }
    private void requireActor(CurrentUser actor) { if(actor==null) throw new BusinessException("UNAUTHENTICATED","请先登录",HttpStatus.UNAUTHORIZED); }
    private void requireWritable(CurrentUser actor) {
        if(!accounts.getAccess(actor.userId()).active()) throw new BusinessException("UNAUTHENTICATED","账号已失效",HttpStatus.UNAUTHORIZED);
        policies.orderedStream().forEach(p->p.requirePublishingAllowed(actor));
    }
    private void record(CurrentUser actor,long id,String action,String content,List<String> topics,List<Long> mediaIds,Long animalId,String referenceType,Long referenceId,String status,int version,String trace,Instant now) {
        db.update("INSERT INTO community_post_history(id,post_id,actor_id,action,content,topics,media_ids,animal_id,reference_type,reference_id,status,resulting_version,request_id,created_at) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                nextId(),id,actor.userId(),action,content,encode(topics),encode(mediaIds),animalId,referenceType,referenceId,status,version,trace,Timestamp.from(now));
        audit.record(new AuditPort.AuditRecord(actor.userId(),action,"COMMUNITY_POST",id,status,null,trace));
        outbox.append(new OutboxPort.DomainEvent(UUID.randomUUID().toString(),"community.post-"+action.toLowerCase(Locale.ROOT)+".v1",1,now,trace,actor.userId(),Map.of("postId",id,"status",status,"version",version)));
    }
    private Post row(ResultSet rs,int n)throws SQLException {
        return new Post(rs.getLong("id"),rs.getLong("author_id"),rs.getString("post_type"),rs.getString("content"),strings(rs.getString("topics")),longs(rs.getString("media_ids")),(Long)rs.getObject("animal_id"),rs.getString("reference_type"),(Long)rs.getObject("reference_id"),rs.getString("visibility"),rs.getString("status"),rs.getInt("version"),rs.getTimestamp("created_at").toInstant(),rs.getTimestamp("updated_at").toInstant());
    }
    private List<String> topics(List<String> input) {
        if(input==null)return List.of();
        if(input.size()>5 || input.stream().anyMatch(t->t==null||t.isBlank()||t.strip().length()>24))throw invalid("最多5个话题，每个1至24字");
        return input.stream().map(String::strip).distinct().toList();
    }
    private void validateContent(String content) {if(content==null||content.isBlank()||content.length()>5000)throw invalid("动态须为1至5000字");}
    private void validateVersion(Integer version) {if(version==null||version<0)throw invalid("版本号无效");}
    private void validatePage(int page,int size,String sort) {if(page<0||size<1||size>50||!Set.of("createdAt,asc","createdAt,desc").contains(sort))throw invalid("分页参数无效");}
    private long nextId(){return random.nextLong(1,1L<<53);}
    private String encode(Object value){try{return json.writeValueAsString(value);}catch(Exception e){throw new IllegalStateException(e);}}
    private String digest(Object value){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(encode(value).getBytes(StandardCharsets.UTF_8)));}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
    private List<String> strings(String value){try{return json.readValue(value,new TypeReference<List<String>>(){});}catch(Exception e){throw new IllegalStateException(e);}}
    private List<Long> longs(String value){try{return json.readValue(value,new TypeReference<List<Long>>(){});}catch(Exception e){throw new IllegalStateException(e);}}
    private static BusinessException invalid(String message){return new BusinessException("INVALID_REQUEST",message,HttpStatus.BAD_REQUEST);}
    private static BusinessException missing(){return new BusinessException("NOT_FOUND","动态不存在",HttpStatus.NOT_FOUND);}
    private static BusinessException conflict(){return new BusinessException("STATE_CONFLICT","动态已被修改或删除，请刷新后重试",HttpStatus.CONFLICT);}
    private static BusinessException unavailable(String code,String message){return new BusinessException(code,message,HttpStatus.SERVICE_UNAVAILABLE);}
}
