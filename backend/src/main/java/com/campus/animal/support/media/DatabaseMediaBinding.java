package com.campus.animal.support.media;

import com.campus.animal.support.api.CurrentUser;
import com.campus.animal.support.api.MediaBindingPort;
import com.campus.animal.support.web.BusinessException;
import java.util.HashSet;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class DatabaseMediaBinding implements MediaBindingPort {
    private final JdbcTemplate db;

    public DatabaseMediaBinding(JdbcTemplate db) { this.db = db; }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void validateAndBind(CurrentUser actor, List<Long> mediaIds, String targetType, long targetId) {
        if (!java.util.Set.of("ANIMAL_CLUE","RESCUE_CLUE").contains(targetType) || targetId <= 0 || mediaIds == null
                || mediaIds.size() > 9 || new HashSet<>(mediaIds).size() != mediaIds.size()) throw invalid();
        for (Long id : mediaIds) {
            if (id == null || id <= 0) throw invalid();
            var rows = db.query("SELECT owner_id, purpose, status FROM media_files WHERE id = ? FOR UPDATE",
                    (rs, n) -> new MediaState(rs.getLong("owner_id"), rs.getString("purpose"),
                            rs.getString("status")), id);
            if (rows.isEmpty() || rows.get(0).ownerId() != actor.userId()) throw forbidden();
            if (!targetType.equals(rows.get(0).purpose()) || !"READY".equals(rows.get(0).status())) throw invalid();
            if (db.queryForObject("SELECT COUNT(*) FROM media_bindings WHERE media_id = ?", Integer.class, id) != 0)
                throw invalid();
            db.update("INSERT INTO media_bindings(media_id, target_type, target_id) VALUES (?, ?, ?)",
                    id, targetType, targetId);
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void validateExistingBindings(CurrentUser actor, String targetType, long targetId) {
        if (!actor.hasRole("ADMIN") || !"ANIMAL_CLUE".equals(targetType) || targetId <= 0) throw forbidden();
        Integer expected = db.queryForObject("SELECT JSON_LENGTH(media_ids) FROM animal_clues WHERE id = ?",
                Integer.class, targetId);
        if (expected == null) throw invalid();
        var ids = db.query("SELECT media_id FROM media_bindings WHERE target_type = ? AND target_id = ? ORDER BY media_id",
                (rs, n) -> rs.getLong(1), targetType, targetId);
        if (ids.size() != expected) throw invalid();
        for (Long id : ids) {
            var rows = db.query("SELECT purpose, status FROM media_files WHERE id = ? FOR UPDATE",
                    (rs, n) -> new MediaState(0, rs.getString("purpose"), rs.getString("status")), id);
            if (rows.isEmpty() || !"ANIMAL_CLUE".equals(rows.get(0).purpose())
                    || !"READY".equals(rows.get(0).status())) throw invalid();
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void validateBoundReferences(CurrentUser actor,List<Long> mediaIds,String targetType,long targetId) {
        if(!java.util.Set.of("ANIMAL_CLUE","RESCUE_CLUE").contains(targetType) || targetId<=0
                || (!actor.hasRole("VOLUNTEER") && !actor.hasRole("ADMIN"))) throw forbidden();
        for(long id:mediaIds) {
            var states=db.query("SELECT status,purpose FROM media_files WHERE id=? FOR UPDATE",
                (r,n)->r.getString("status")+":"+r.getString("purpose"),id);
            if(states.isEmpty() || !states.get(0).equals("READY:"+targetType)) throw invalid();
            if(db.queryForObject("SELECT COUNT(*) FROM media_bindings WHERE media_id=? AND target_type=? AND target_id=?",Integer.class,id,targetType,targetId)!=1) throw invalid();
        }
        if(db.queryForObject("SELECT COUNT(*) FROM media_bindings WHERE target_type=? AND target_id=?",Integer.class,targetType,targetId)!=mediaIds.size()) throw invalid();
    }

    private static BusinessException invalid() {
        return new BusinessException("MEDIA_NOT_READY", "附件不存在、用途不符或已经被引用", HttpStatus.UNPROCESSABLE_ENTITY);
    }
    private static BusinessException forbidden() {
        return new BusinessException("MEDIA_FORBIDDEN", "无权使用该附件", HttpStatus.FORBIDDEN);
    }
    private record MediaState(long ownerId, String purpose, String status) {}
}
