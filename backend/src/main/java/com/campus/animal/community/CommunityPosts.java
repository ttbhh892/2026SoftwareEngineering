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
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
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
    private final ObjectProvider<CommunityReferencePort> references;
    private final ObjectProvider<CommunityWritePolicy> policies;
    private final ObjectProvider<MediaBindingPort> media;
    private final boolean communityMediaEnabled;
    private final int publishPerMinute;
    private final Map<Long, long[]> quota = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();

    public CommunityPosts(JdbcTemplate db, ObjectMapper json, AuditPort audit, OutboxPort outbox,
            IdempotencyPort idempotency, UserAccessPort accounts, ObjectProvider<CommunityReferencePort> references,
            ObjectProvider<CommunityWritePolicy> policies, ObjectProvider<MediaBindingPort> media,
            @Value("${community.media-binding-enabled:false}") boolean communityMediaEnabled,
            @Value("${community.publish-per-minute:5}") int publishPerMinute) {
        this.db=db; this.json=json; this.audit=audit; this.outbox=outbox; this.idempotency=idempotency;
        this.accounts=accounts; this.references=references; this.policies=policies; this.media=media;
        this.communityMediaEnabled=communityMediaEnabled; this.publishPerMinute=publishPerMinute;
    }

    public record Create(String postType, String content, List<String> topics, List<Long> mediaIds,
            String visibility, Long animalId, Long rescueEventId, Long adoptionRelationId) {}
    public record Edit(String content, List<String> topics, Integer version) {}
    public record Version(Integer version) {}
    public record Ref(long id) {}
    public record Result(long id, String status, int version) {}
    public record Post(long id, long authorId, String postType, String content, List<String> topics,
            List<Long> mediaIds, String referenceType, Long referenceId, String visibility,
            String status, int version, Instant createdAt, Instant updatedAt) {}
    public record Page<T>(List<T> items, int page, int size, long total) {}
    public record History(String action, String content, List<String> topics, String status, int version, Instant createdAt) {}
    public record Capabilities(boolean publicText, boolean communityImages, List<String> referenceTypes,
            List<String> visibilities, boolean adoptionDiary, int maxContentLength, int publishPerMinute) {}

    public Capabilities capabilities() {
        var types=List.of("ANIMAL","RESCUE","ADOPTION").stream()
                .filter(type -> references.orderedStream().anyMatch(port -> port.supports(type))).toList();
        return new Capabilities(true, communityMediaEnabled && media.getIfAvailable()!=null,
                types, List.of("PUBLIC"), false, 5000, publishPerMinute);
    }

    public Page<Post> list(CurrentUser actor, String view, String topic, String referenceType, Long referenceId,
            int page, int size, String sort) {
        validatePage(page,size,sort);
        if (!Set.of("PUBLIC","MINE").contains(view)) throw invalid("查询视图无效");
        if (view.equals("MINE")) requireActor(actor);
        if (topic==null) topic="";
        if (topic.length()>24) throw invalid("话题过长");
        if ((referenceType==null)!=(referenceId==null)) throw invalid("关联筛选须同时包含类型和编号");
        if (referenceType!=null && (!Set.of("ANIMAL","RESCUE","ADOPTION").contains(referenceType) || referenceId<=0)) throw invalid("关联筛选无效");
        var values=new ArrayList<Object>();
        String filter=" WHERE visibility='PUBLIC'";
        if (view.equals("MINE")) { filter+=" AND author_id=?"; values.add(actor.userId()); }
        else filter+=" AND status='VISIBLE'";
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
                (rs,n)->new History(rs.getString("action"),rs.getString("content"),strings(rs.getString("topics")),rs.getString("status"),rs.getInt("resulting_version"),rs.getTimestamp("created_at").toInstant()),id,size,(long)page*size);
        return new Page<>(items,page,size,total);
    }

    @Transactional
    public Ref create(CurrentUser actor,Create cmd,String key,String trace) {
        requireActor(actor); validateCreate(cmd);
        if (key==null || key.isBlank() || key.length()<8 || key.length()>80) throw invalid("幂等键长度必须为8至80");
        var ctx=new IdempotencyPort.IdempotencyContext(actor.userId(),"POST /api/v1/community/posts",key,
                digest(cmd),Duration.ofDays(1),Ref.class,201);
        return idempotency.execute(ctx,()->{
            requireWritable(actor); throttle(actor.userId());
            String type=null; Long referenceId=null;
            if(cmd.animalId()!=null) {type="ANIMAL";referenceId=cmd.animalId();}
            if(cmd.rescueEventId()!=null) {type="RESCUE";referenceId=cmd.rescueEventId();}
            if(cmd.adoptionRelationId()!=null) {type="ADOPTION";referenceId=cmd.adoptionRelationId();}
            if(type!=null) validateReference(actor,type,referenceId);
            long id=nextId(); Instant now=Instant.now();
            List<Long> mediaIds=cmd.mediaIds()==null?List.of():cmd.mediaIds();
            if(!mediaIds.isEmpty() && (!communityMediaEnabled || media.getIfAvailable()==null))
                throw unavailable("COMMUNITY_MEDIA_UNAVAILABLE","社区图片绑定尚未接通，请先发布文字动态");
            db.update("INSERT INTO community_posts(id,author_id,post_type,content,topics,media_ids,reference_type,reference_id,visibility,status,created_at,updated_at) VALUES(?,?,?,?,?,?,?,?,?,'VISIBLE',?,?)",
                    id,actor.userId(),"UPDATE",cmd.content().strip(),encode(topics(cmd.topics())),encode(mediaIds),type,referenceId,"PUBLIC",Timestamp.from(now),Timestamp.from(now));
            if(!mediaIds.isEmpty()) media.getObject().validateAndBind(actor,mediaIds,"COMMUNITY_POST",id);
            record(actor,id,"CREATE",cmd.content().strip(),topics(cmd.topics()),"VISIBLE",0,trace,now);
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
        Instant now=Instant.now();
        if(db.update("UPDATE community_posts SET content=?,topics=?,version=version+1,updated_at=? WHERE id=? AND version=? AND status='VISIBLE'",
                cmd.content().strip(),encode(tags),Timestamp.from(now),id,cmd.version())!=1) throw conflict();
        record(actor,id,"EDIT",cmd.content().strip(),tags,"VISIBLE",cmd.version()+1,trace,now);
        return new Result(id,"VISIBLE",cmd.version()+1);
    }

    @Transactional
    public Result delete(CurrentUser actor,long id,Integer version,String trace) {
        requireActor(actor); validateVersion(version);
        Post before=lockOwned(actor,id);
        if(before.version()!=version || !before.status().equals("VISIBLE")) throw conflict();
        Instant now=Instant.now();
        if(db.update("UPDATE community_posts SET status='DELETED',version=version+1,updated_at=? WHERE id=? AND version=? AND status='VISIBLE'",Timestamp.from(now),id,version)!=1) throw conflict();
        record(actor,id,"DELETE",before.content(),before.topics(),"DELETED",version+1,trace,now);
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
        int refs=0;
        for(Long id:Arrays.asList(cmd.animalId(),cmd.rescueEventId(),cmd.adoptionRelationId())) if(id!=null) {if(id<=0)throw invalid("关联编号无效");refs++;}
        if(refs>1) throw invalid("一次只能关联一个对象");
        if(cmd.mediaIds()!=null && (cmd.mediaIds().size()>9 || cmd.mediaIds().stream().anyMatch(id->id==null||id<=0)
                || new HashSet<>(cmd.mediaIds()).size()!=cmd.mediaIds().size())) throw invalid("图片编号无效或重复");
    }
    private void validateReference(CurrentUser actor,String type,long id) {
        var ports=references.orderedStream().filter(p->p.supports(type)).toList();
        if(ports.isEmpty()) throw unavailable("REFERENCE_SERVICE_UNAVAILABLE","关联对象的公开校验端口尚未接通");
        if(ports.size()!=1 || !ports.get(0).canReference(actor,type,id)) throw new BusinessException("REFERENCE_FORBIDDEN","无权关联该对象",HttpStatus.FORBIDDEN);
    }
    private void requireActor(CurrentUser actor) { if(actor==null) throw new BusinessException("UNAUTHENTICATED","请先登录",HttpStatus.UNAUTHORIZED); }
    private void requireWritable(CurrentUser actor) {
        if(!accounts.getAccess(actor.userId()).active()) throw new BusinessException("UNAUTHENTICATED","账号已失效",HttpStatus.UNAUTHORIZED);
        policies.orderedStream().forEach(p->p.requirePublishingAllowed(actor));
    }
    private void throttle(long actor) {
        long minute=Instant.now().getEpochSecond()/60;
        quota.entrySet().removeIf(e->e.getValue()[0]<minute-1);
        quota.compute(actor,(id,window)->{
            if(window==null||window[0]!=minute)window=new long[]{minute,0};
            if(window[1]>=publishPerMinute)throw new BusinessException("RATE_LIMITED","发布过于频繁，请稍后再试",HttpStatus.TOO_MANY_REQUESTS);
            return new long[]{minute,window[1]+1};
        });
    }
    private void record(CurrentUser actor,long id,String action,String content,List<String> topics,String status,int version,String trace,Instant now) {
        db.update("INSERT INTO community_post_history(id,post_id,actor_id,action,content,topics,status,resulting_version,request_id,created_at) VALUES(?,?,?,?,?,?,?,?,?,?)",
                nextId(),id,actor.userId(),action,content,encode(topics),status,version,trace,Timestamp.from(now));
        audit.record(new AuditPort.AuditRecord(actor.userId(),action,"COMMUNITY_POST",id,status,null,trace));
        outbox.append(new OutboxPort.DomainEvent(UUID.randomUUID().toString(),"community.post-"+action.toLowerCase(Locale.ROOT)+".v1",1,now,trace,actor.userId(),Map.of("postId",id,"status",status,"version",version)));
    }
    private Post row(ResultSet rs,int n)throws SQLException {
        return new Post(rs.getLong("id"),rs.getLong("author_id"),rs.getString("post_type"),rs.getString("content"),strings(rs.getString("topics")),longs(rs.getString("media_ids")),rs.getString("reference_type"),(Long)rs.getObject("reference_id"),rs.getString("visibility"),rs.getString("status"),rs.getInt("version"),rs.getTimestamp("created_at").toInstant(),rs.getTimestamp("updated_at").toInstant());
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
