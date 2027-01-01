package com.campus.animal.animal.application;

import com.campus.animal.animal.api.AreaQuery;
import com.campus.animal.animal.domain.*;
import com.campus.animal.animal.infrastructure.ClueMapper;
import com.campus.animal.support.api.*;
import com.campus.animal.support.web.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.security.MessageDigest;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.LongSupplier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AnimalClueApplicationService {
    private final AnimalClueRepository clues;
    private final AnimalRepository animals;
    private final AreaQuery areas;
    private final ClueMapper history;
    private final IdempotencyPort idempotency;
    private final AuditPort audit;
    private final OutboxPort outbox;
    private final ObjectProvider<MediaBindingPort> media;
    private final ObjectMapper json;
    private final Clock clock;
    private final LongSupplier ids;

    public AnimalClueApplicationService(AnimalClueRepository clues, AnimalRepository animals, AreaQuery areas,
            ClueMapper history, IdempotencyPort idempotency, AuditPort audit, OutboxPort outbox,
            ObjectProvider<MediaBindingPort> media, ObjectMapper json,
            @Qualifier("animalClock") Clock clock, @Qualifier("animalIds") LongSupplier ids) {
        this.clues=clues; this.animals=animals; this.areas=areas; this.history=history;
        this.idempotency=idempotency; this.audit=audit; this.outbox=outbox;
        this.media=media; this.json=json; this.clock=clock; this.ids=ids;
    }
    @Transactional
    public ClueCommands.ResourceRef create(CurrentUser actor, ClueCommands.Create cmd, String key, String requestId) {
        if (key==null || key.length()<8 || key.length()>80 || key.isBlank()) throw invalid("幂等键长度必须为8至80");
        if (cmd.areaId()<=0 || cmd.appearance()==null || cmd.appearance().isBlank()
                || cmd.appearance().length()>1000 || cmd.foundAt()==null || cmd.foundAt().isAfter(clock.instant())
                || cmd.mediaIds().size()>9 || cmd.mediaIds().stream().anyMatch(id->id==null || id<=0)
                || new HashSet<>(cmd.mediaIds()).size()!=cmd.mediaIds().size()) throw invalid("线索字段或附件不合法");
        var ctx=new IdempotencyPort.IdempotencyContext(actor.userId(),"POST /api/v1/animal-clues",key,
                digest(cmd),Duration.ofDays(1),ClueCommands.ResourceRef.class,201);
        return idempotency.execute(ctx,()-> {
            requireArea(cmd.areaId());
            var clue=AnimalClue.submitted(ids.getAsLong(),actor.userId(),cmd.areaId(),cmd.appearance(),
                    cmd.foundAt(),cmd.mediaIds(),now());
            clues.insert(clue);
            if (!clue.mediaIds().isEmpty()) media().validateAndBind(actor,clue.mediaIds(),"ANIMAL_CLUE",clue.id());
            record(actor,clue,"SUBMIT",null,requestId,"animal.clue-submitted.v1");
            return new ClueCommands.ResourceRef(clue.id());
        });
    }
    @Transactional
    public ClueCommands.StatusResult review(CurrentUser actor,long id,ClueCommands.Review cmd,String requestId) {
        requireReviewer(actor);
        var before=lockClue(id);
        before.requireVersion(cmd.version());
        // Domain validates ownership and legal transition before consulting another aggregate.
        var after=before.review(actor.userId(),actor.hasRole("ADMIN"),cmd.decision(),cmd.targetAnimalId(),cmd.note(),now());
        if (cmd.decision()==ReviewDecision.RECOMMEND_LINK_ANIMAL) requireTarget(cmd.targetAnimalId());
        save(before,after);
        decision(actor,before,after,cmd.decision().name(),cmd.note(),requestId);
        record(actor,after,cmd.decision().name(),cmd.note(),requestId,
                cmd.decision()==ReviewDecision.REQUEST_MORE_INFO ? "animal.clue-more-info-requested.v1" : "animal.clue-reviewed.v1");
        return result(after);
    }
    @Transactional
    public ClueCommands.StatusResult approve(CurrentUser actor,long id,ClueCommands.Approve cmd,String requestId) {
        if (!actor.hasRole("ADMIN")) throw forbidden();
        var before=lockClue(id);
        before.requireVersion(cmd.version());
        if (before.status()!=ClueStatus.PENDING_APPROVAL) throw conflict("线索没有待批准建议");
        if (cmd.decision()!=ApprovalDecision.APPROVE_CREATE_ANIMAL && (cmd.species()!=null || cmd.displayName()!=null))
            throw invalid("仅批准新建时可指定动物种类和名称");
        AnimalClue after;
        if (cmd.decision()==ApprovalDecision.RETURN_FOR_REVIEW) {
            if (cmd.targetAnimalId()!=null) throw invalid("退回不能指定关联动物");
            after=before.approve(cmd.decision(),null,cmd.reason(),now());
        } else {
            requireArea(before.areaId());
            if (!before.mediaIds().isEmpty()) media().validateBoundReferences(actor,before.mediaIds(),"ANIMAL_CLUE",before.id());
            long animalId;
            if (cmd.decision()==ApprovalDecision.APPROVE_CREATE_ANIMAL) {
                if (cmd.species()==null || cmd.targetAnimalId()!=null) throw invalid("批准新建必须指定种类且不能指定关联目标");
                if (before.recommendation()!=ReviewDecision.RECOMMEND_CREATE_ANIMAL) throw conflict("与已保存的新建建议不一致");
                animalId=ids.getAsLong();
                animals.insert(new Animal(animalId,before.areaId(),cmd.displayName(),cmd.species(),
                        before.appearance(),AnimalStatus.NORMAL,0,now(),now()));
            } else {
                if (cmd.decision()!=ApprovalDecision.APPROVE_LINK_ANIMAL || cmd.targetAnimalId()==null
                        || !cmd.targetAnimalId().equals(before.targetAnimalId())
                        || before.recommendation()!=ReviewDecision.RECOMMEND_LINK_ANIMAL)
                    throw conflict("与已保存的关联建议不一致");
                animalId=requireTarget(cmd.targetAnimalId()).id();
            }
            after=before.approve(cmd.decision(),animalId,cmd.reason(),now());
        }
        save(before,after);
        decision(actor,before,after,cmd.decision().name(),cmd.reason(),requestId);
        record(actor,after,cmd.decision().name(),cmd.reason(),requestId,
                cmd.decision()==ApprovalDecision.RETURN_FOR_REVIEW ? "animal.clue-returned.v1" : "animal.clue-approved.v1");
        return result(after);
    }
    private void save(AnimalClue before,AnimalClue after) {
        if (!clues.update(after,before.version())) throw conflict("记录已更新，请刷新后重试");
    }
    private AnimalClue lockClue(long id) {
        return clues.lockById(id).orElseThrow(()->new BusinessException("NOT_FOUND","资源不存在",HttpStatus.NOT_FOUND));
    }
    private Animal requireTarget(Long id) {
        if (id==null) throw invalid("缺少关联目标");
        Animal target=animals.lockById(id).orElseThrow(()->invalid("关联目标不存在或不可用"));
        if (!target.status().isPublic()) throw invalid("关联目标不存在或不可用");
        return target;
    }
    private void requireArea(long id) {
        if (areas.getPublic(id).isEmpty()) throw invalid("区域不存在");
    }
    private MediaBindingPort media() {
        var port=media.getIfAvailable();
        if (port==null) throw new BusinessException("MEDIA_SERVICE_UNAVAILABLE","图片服务尚未接入，请稍后重试",HttpStatus.SERVICE_UNAVAILABLE);
        return port;
    }
    private void decision(CurrentUser actor,AnimalClue before,AnimalClue after,String action,String reason,String requestId) {
        history.appendDecision(ids.getAsLong(),after.id(),actor.userId(),action,before.status().name(),after.status().name(),
                after.animalId()!=null ? after.animalId() : after.targetAnimalId(),reason,after.version(),requestId,now());
    }
    private void record(CurrentUser actor,AnimalClue c,String action,String reason,String requestId,String event) {
        audit.record(new AuditPort.AuditRecord(actor.userId(),action,"ANIMAL_CLUE",c.id(),"SUCCESS",reason,requestId));
        outbox.append(new OutboxPort.DomainEvent(UUID.randomUUID().toString(),event,1,now(),requestId,c.reporterId(),
                Map.of("clueId",c.id(),"status",c.status().name())));
    }
    private String digest(Object cmd) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.writeValueAsBytes(cmd))); }
        catch (Exception ex) { throw new IllegalStateException("Cannot encode clue request",ex); }
    }
    private Instant now() { return clock.instant().truncatedTo(ChronoUnit.MILLIS); }
    private static ClueCommands.StatusResult result(AnimalClue c) { return new ClueCommands.StatusResult(c.id(),c.status(),c.version()); }
    private static void requireReviewer(CurrentUser actor) {
        if (!actor.hasRole("ADMIN") && !actor.hasRole("VOLUNTEER")) throw forbidden();
    }
    private static BusinessException forbidden() { return new BusinessException("FORBIDDEN","权限不足",HttpStatus.FORBIDDEN); }
    private static BusinessException invalid(String message) { return new BusinessException("INVALID_REQUEST",message,HttpStatus.UNPROCESSABLE_ENTITY); }
    private static BusinessException conflict(String message) { return new BusinessException("STATE_CONFLICT",message,HttpStatus.CONFLICT); }
}
