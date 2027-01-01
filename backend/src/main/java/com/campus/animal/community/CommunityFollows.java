package com.campus.animal.community;

import com.campus.animal.auth.api.UserAccessPort;
import com.campus.animal.support.api.*;
import com.campus.animal.support.web.BusinessException;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Animal-follow subset of #54, needed for #51's followed-animal feed; no reactions/comments here. */
@Service
@Transactional(readOnly=true)
public class CommunityFollows {
    private final JdbcTemplate db; private final CommunityReferences references; private final UserAccessPort accounts;
    private final AuditPort audit; private final OutboxPort outbox;
    CommunityFollows(JdbcTemplate db, CommunityReferences references, UserAccessPort accounts, AuditPort audit, OutboxPort outbox) {
        this.db=db;this.references=references;this.accounts=accounts;this.audit=audit;this.outbox=outbox;
    }
    public record Follow(long animalId, Instant createdAt) {}
    public record FollowResult(long animalId, boolean followed) {}
    public record Page(List<Follow> items,int page,int size,long total) {}
    public Page mine(CurrentUser actor,int page,int size) {
        require(actor); if(page<0||size<1||size>50)throw new BusinessException("VALIDATION_ERROR","分页参数无效",HttpStatus.BAD_REQUEST);
        long total=db.queryForObject("SELECT COUNT(*) FROM animal_follows WHERE user_id=?",Long.class,actor.userId());
        var items=db.query("SELECT animal_id,created_at FROM animal_follows WHERE user_id=? ORDER BY created_at DESC,animal_id DESC LIMIT ? OFFSET ?",
            (rs,n)->new Follow(rs.getLong(1),rs.getTimestamp(2).toInstant()),actor.userId(),size,(long)page*size);
        return new Page(items,page,size,total);
    }
    @Transactional public FollowResult set(CurrentUser actor,long animalId,boolean follow,String trace) {
        require(actor); if(animalId<=0)throw new BusinessException("VALIDATION_ERROR","动物编号无效",HttpStatus.BAD_REQUEST);
        if(!accounts.getAccess(actor.userId()).active())throw new BusinessException("UNAUTHENTICATED","账号已失效",HttpStatus.UNAUTHORIZED);
        int changed;
        if(follow) {references.require(actor,"ANIMAL",animalId); changed=db.update("INSERT IGNORE INTO animal_follows(user_id,animal_id,created_at) VALUES(?,?,CURRENT_TIMESTAMP(3))",actor.userId(),animalId);}
        else changed=db.update("DELETE FROM animal_follows WHERE user_id=? AND animal_id=?",actor.userId(),animalId);
        if(changed>0) {
            String action=follow?"FOLLOW":"UNFOLLOW";
            audit.record(new AuditPort.AuditRecord(actor.userId(),action,"ANIMAL_FOLLOW",animalId,"SUCCESS",null,trace));
            outbox.append(new OutboxPort.DomainEvent(UUID.randomUUID().toString(),"community.animal-"+action.toLowerCase(Locale.ROOT)+".v1",1,Instant.now(),trace,actor.userId(),Map.of("animalId",animalId)));
        }
        return new FollowResult(animalId,follow);
    }
    private static void require(CurrentUser actor) {if(actor==null)throw new BusinessException("UNAUTHENTICATED","请先登录",HttpStatus.UNAUTHORIZED);}
}
