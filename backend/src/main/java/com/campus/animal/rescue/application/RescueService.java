package com.campus.animal.rescue.application;
import com.campus.animal.rescue.domain.RescueClue;
import com.campus.animal.rescue.infrastructure.*;
import com.campus.animal.animal.api.*;
import com.campus.animal.support.api.*;
import com.campus.animal.support.web.BusinessException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.security.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import java.util.function.Supplier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static com.campus.animal.rescue.application.RescueCommands.*;
@Service
@Transactional
public class RescueService {
    private final RescueRepository repo; private final AreaQuery areas; private final RescueAnimalPort animals;
    private final MediaBindingPort media; private final IdempotencyPort idem; private final AuditPort audit; private final OutboxPort outbox;
    private final RescuePrivateFields privacy; private final ObjectMapper json; private final SecureRandom ids=new SecureRandom();
    public RescueService(RescueRepository repo,AreaQuery areas,RescueAnimalPort animals,MediaBindingPort media,
            IdempotencyPort idem,AuditPort audit,OutboxPort outbox,RescuePrivateFields privacy,ObjectMapper json) {
        this.repo=repo; this.areas=areas; this.animals=animals; this.media=media; this.idem=idem; this.audit=audit; this.outbox=outbox; this.privacy=privacy; this.json=json;
    }
    private long id() { return ids.nextLong(1,1L<<53); }
    private Timestamp now() { return Timestamp.from(Instant.now()); }
    public Ref submit(CurrentUser actor,Submit cmd,String key,String requestId) {
        return once(actor,"POST /api/v1/rescue-clues",cmd,key,()->{
            if(areas.getPublic(cmd.areaId()).isEmpty() || new HashSet<>(cmd.mediaIds()).size()!=cmd.mediaIds().size()) throw invalid("区域或附件无效");
            long id=id(); String secret=null;
            if(cmd.preciseLocation()!=null || cmd.contact()!=null) {
                Map<String,String> fields=new LinkedHashMap<>(); fields.put("preciseLocation",cmd.preciseLocation()); fields.put("contact",cmd.contact());
                secret=privacy.seal(encode(fields),id);
            }
            repo.jdbc().update("INSERT INTO rescue_clues(id,reporter_id,area_id,summary,private_data,media_ids,status,created_at,updated_at) VALUES(?,?,?,?,?,?,'PENDING_VERIFICATION',?,?)",
                id,actor.userId(),cmd.areaId(),cmd.summary(),secret,encode(cmd.mediaIds()),now(),now());
            media.validateAndBind(actor,cmd.mediaIds(),"RESCUE_CLUE",id);
            record(actor,id,"SUBMIT_RESCUE_CLUE",requestId); return new Ref(id);
        });
    }
    public Status verify(CurrentUser actor,long id,Verify cmd,String requestId) {
        reviewer(actor); var c=locked(id,cmd.version()); String next;
        try { next=c.verifiedStatus(cmd.decision()); } catch(IllegalStateException e) { throw conflict(e.getMessage()); }
        repo.jdbc().update("UPDATE rescue_clues SET status=?,verifier_id=?,reason=?,version=version+1,updated_at=? WHERE id=?",next,actor.userId(),cmd.reason(),now(),id);
        record(actor,id,"VERIFY_RESCUE_CLUE",requestId); return new Status(id,next,c.version()+1);
    }
    public Status assess(CurrentUser actor,long id,Assess cmd,String requestId) {
        reviewer(actor); var c=locked(id,cmd.version()); assigned(actor,c);
        if(!c.status().equals("VERIFIED")) throw conflict("线索尚未核实或已评估");
        repo.jdbc().update("INSERT INTO rescue_assessments(id,clue_id,assessor_id,urgency,facts,measures,created_at) VALUES(?,?,?,?,?,?,?)",
            id(),id,actor.userId(),cmd.urgency().name(),cmd.facts(),cmd.measures(),now());
        repo.jdbc().update("UPDATE rescue_clues SET status='ASSESSED',version=version+1,updated_at=? WHERE id=?",now(),id);
        record(actor,id,"ASSESS_RESCUE_CLUE",requestId); return new Status(id,"ASSESSED",c.version()+1);
    }
    public Ref convert(CurrentUser actor,long clueId,Convert cmd,String requestId) {
        reviewer(actor); var c=locked(clueId,cmd.version()); assigned(actor,c);
        if(!c.status().equals("ASSESSED")) throw conflict("需要完成现场评估后才能建立事件");
        var assessment=repo.jdbc().queryForMap("SELECT id,urgency FROM rescue_assessments WHERE clue_id=?",clueId);
        media.validateBoundReferences(actor,mediaIds(c),"RESCUE_CLUE",clueId);
        long animalId;
        if(cmd.animalId()!=null) {
            if(cmd.species()!=null || cmd.appearance()!=null || cmd.displayName()!=null) throw invalid("关联已有动物时不能提交建档字段");
            animalId=animals.requireAvailable(cmd.animalId());
        } else {
            if(cmd.species()==null || cmd.appearance()==null || cmd.appearance().isBlank()) throw invalid("新建档案需要动物种类和外观");
            animalId=animals.create(actor,c.areaId(),cmd.species(),cmd.appearance(),cmd.displayName());
        }
        long id=id(); insertCase(id,clueId,((Number)assessment.get("id")).longValue(),animalId,actor,(String)assessment.get("urgency"),c.summary());
        repo.jdbc().update("UPDATE rescue_clues SET status='CONVERTED',version=version+1,updated_at=? WHERE id=?",now(),clueId);
        record(actor,id,"CREATE_RESCUE_CASE",requestId); return new Ref(id);
    }
    // Existing contract retained for qualified volunteers recording an already-assessed known animal.
    public Ref createCase(CurrentUser actor,CreateCase cmd,String key,String requestId) {
        reviewer(actor);
        return once(actor,"POST /api/v1/rescue-cases",cmd,key,()->{
            long animal=animals.requireAvailable(cmd.animalId()), assessment=id(), id=id();
            repo.jdbc().update("INSERT INTO rescue_assessments(id,assessor_id,urgency,facts,measures,created_at) VALUES(?,?,?,?,?,?)",
                assessment,actor.userId(),cmd.urgency().name(),cmd.summary(),"待分派人员进一步制定措施",now());
            insertCase(id,null,assessment,animal,actor,cmd.urgency().name(),cmd.summary());
            record(actor,id,"CREATE_RESCUE_CASE",requestId); return new Ref(id);
        });
    }
    private void insertCase(long id,Long clue,long assessment,long animal,CurrentUser actor,String urgency,String summary) {
        repo.jdbc().update("INSERT INTO rescue_cases(id,clue_id,assessment_id,animal_id,owner_id,urgency,summary,status,created_at,updated_at) VALUES(?,?,?,?,?,?,?,'PENDING_DISPATCH',?,?)",
            id,clue,assessment,animal,actor.userId(),urgency,summary,now(),now());
    }
    @Transactional(readOnly=true)
    public Map<String,Object> listClues(CurrentUser actor,String view,int page,int size) {
        page(page,size); String filter; Object[] args;
        if(view.equals("MINE")) { filter="reporter_id=?"; args=new Object[]{actor.userId()}; }
        else if(view.equals("VERIFICATION")) { reviewer(actor); filter="status IN ('PENDING_VERIFICATION','VERIFIED','ASSESSED')";
            if(!actor.hasRole("ADMIN")) { filter+=" AND (verifier_id IS NULL OR verifier_id=?)"; args=new Object[]{actor.userId()}; } else args=new Object[0];
        } else throw bad("查询视角无效");
        List<Object> values=new ArrayList<>(Arrays.asList(args)); values.add(size); values.add((long)page*size);
        var items=repo.jdbc().query("SELECT id FROM rescue_clues WHERE "+filter+" ORDER BY created_at DESC,id DESC LIMIT ? OFFSET ?",
            (r,n)->clue(actor,r.getLong(1)),values.toArray());
        return Map.of("items",items,"page",page,"size",size,"total",repo.jdbc().queryForObject("SELECT COUNT(*) FROM rescue_clues WHERE "+filter,Long.class,args));
    }
    @Transactional(readOnly=true)
    public Map<String,Object> clue(CurrentUser actor,long id) {
        var c=repo.find(id,false).orElseThrow(RescueService::missing);
        if(!canRead(actor,c)) throw missing();
        Map<String,Object> result=new LinkedHashMap<>(); result.put("id",id);result.put("areaId",c.areaId());result.put("areaName",areas.getPublic(c.areaId()).orElseThrow().publicName());
        result.put("summary",c.summary()); result.put("status",c.status());result.put("version",c.version());result.put("reason",c.reason());result.put("mediaIds",mediaIds(c));
        result.put("assessment",repo.jdbc().queryForList("SELECT urgency,facts,measures FROM rescue_assessments WHERE clue_id=?",id).stream().findFirst().orElse(null));
        result.put("caseId",repo.jdbc().query("SELECT id FROM rescue_cases WHERE clue_id=?",(r,n)->r.getLong(1),id).stream().findFirst().orElse(null));
        if(c.privateData()!=null) result.put("privateDetails",decode(privacy.open(c.privateData(),id)));
        return result;
    }
    @Transactional(readOnly=true)
    public Map<String,Object> listCases(int page,int size,String status) {
        page(page,size);
        if(status!=null) try { com.campus.animal.rescue.domain.RescueCaseStatus.valueOf(status); } catch(Exception e) { throw bad("事件状态无效"); }
        String filter=status==null?"":" WHERE status=?"; List<Object> args=new ArrayList<>(); if(status!=null) args.add(status);
        long total=repo.jdbc().queryForObject("SELECT COUNT(*) FROM rescue_cases"+filter,Long.class,args.toArray());
        args.add(size);args.add((long)page*size);
        var items=repo.jdbc().query("SELECT id FROM rescue_cases"+filter+" ORDER BY created_at DESC,id DESC LIMIT ? OFFSET ?",(r,n)->caseDetail(null,r.getLong(1)),args.toArray());
        return Map.of("items",items,"page",page,"size",size,"total",total);
    }
    @Transactional(readOnly=true)
    public Map<String,Object> caseDetail(CurrentUser actor,long id) {
        var rows=repo.jdbc().queryForList("SELECT * FROM rescue_cases WHERE id=?",id); if(rows.isEmpty()) throw missing(); var c=rows.get(0);
        Map<String,Object> result=new LinkedHashMap<>(); result.put("id",id);result.put("animalId",c.get("animal_id")); result.put("urgency",c.get("urgency"));
        result.put("status",c.get("status"));result.put("version",c.get("version"));result.put("summary","救助事件进展");
        if(actor!=null && (actor.hasRole("ADMIN") || isReviewer(actor) && ((Number)c.get("owner_id")).longValue()==actor.userId())) {
            result.put("summary",c.get("summary"));result.put("assessment",repo.jdbc().queryForMap("SELECT urgency,facts,measures FROM rescue_assessments WHERE id=?",c.get("assessment_id")));
            if(c.get("clue_id")!=null) result.put("sourceClue",clue(actor,((Number)c.get("clue_id")).longValue()));
        }
        return result;
    }
    public boolean canRead(CurrentUser actor,RescueClue c) {
        return actor!=null && (actor.userId()==c.reporterId() || actor.hasRole("ADMIN") || isReviewer(actor) &&
            (c.verifierId()!=null && c.verifierId()==actor.userId() || c.status().equals("PENDING_VERIFICATION") && c.verifierId()==null));
    }
    private List<Long> mediaIds(RescueClue c) { try { return json.readValue(c.mediaIds(),new TypeReference<List<Long>>(){}); } catch(Exception e) { throw new IllegalStateException(e); } }
    private Object decode(String value) { try { return json.readValue(value,Object.class); } catch(Exception e) { throw new IllegalStateException(e); } }
    private RescueClue locked(long id,int version) { var c=repo.find(id,true).orElseThrow(RescueService::missing); if(c.version()!=version) throw conflict("记录已更新，请刷新后重试"); return c; }
    private void assigned(CurrentUser actor,RescueClue c) { if(!actor.hasRole("ADMIN") && !Objects.equals(c.verifierId(),actor.userId())) throw forbidden(); }
    private static boolean isReviewer(CurrentUser actor) { return actor.hasRole("ADMIN") || actor.hasRole("VOLUNTEER"); }
    private static void reviewer(CurrentUser actor) { if(!isReviewer(actor)) throw forbidden(); }
    private static void page(int page,int size) { if(page<0 || size<1 || size>100) throw bad("分页参数无效"); }
    private Ref once(CurrentUser actor,String endpoint,Object cmd,String key,Supplier<Ref> action) {
        if(key==null || key.isBlank() || key.length()<8 || key.length()>80) throw bad("幂等键长度应为8至80");
        String digest; try { digest=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(encode(cmd).getBytes(java.nio.charset.StandardCharsets.UTF_8))); } catch(Exception e) { throw new IllegalStateException(e); }
        return idem.execute(new IdempotencyPort.IdempotencyContext(actor.userId(),endpoint,key,digest,Duration.ofDays(1),Ref.class,201),action);
    }
    private String encode(Object object) { try { return json.writeValueAsString(object); } catch(Exception e) { throw new IllegalStateException(e); } }
    private void record(CurrentUser actor,long id,String action,String requestId) {
        audit.record(new AuditPort.AuditRecord(actor.userId(),action,action.equals("CREATE_RESCUE_CASE")?"RESCUE_CASE":"RESCUE_CLUE",id,"SUCCESS",null,requestId));
        outbox.append(new OutboxPort.DomainEvent(UUID.randomUUID().toString(),"rescue."+action.toLowerCase(Locale.ROOT)+".v1",1,Instant.now(),requestId,actor.userId(),Map.of("resourceId",id,"action",action)));
    }
    private static BusinessException invalid(String m) { return new BusinessException("INVALID_REQUEST",m,HttpStatus.UNPROCESSABLE_ENTITY); }
    private static BusinessException bad(String m) { return new BusinessException("INVALID_REQUEST",m,HttpStatus.BAD_REQUEST); }
    private static BusinessException conflict(String m) { return new BusinessException("STATE_CONFLICT",m,HttpStatus.CONFLICT); }
    private static BusinessException missing() { return new BusinessException("NOT_FOUND","资源不存在",HttpStatus.NOT_FOUND); }
    private static BusinessException forbidden() { return new BusinessException("FORBIDDEN","无权处理该线索",HttpStatus.FORBIDDEN); }
}
