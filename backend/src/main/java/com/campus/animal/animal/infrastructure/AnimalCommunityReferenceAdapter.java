package com.campus.animal.animal.infrastructure;

import com.campus.animal.auth.api.UserAccessPort;
import com.campus.animal.community.api.CommunityReferencePort;
import com.campus.animal.support.api.CurrentUser;
import com.campus.animal.support.web.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** #76: the owning animal domain authorizes public community references. */
@Component
public class AnimalCommunityReferenceAdapter implements CommunityReferencePort {
    private static final String TYPE = "ANIMAL";
    private final AnimalMapper mapper;
    private final UserAccessPort accounts;

    public AnimalCommunityReferenceAdapter(AnimalMapper mapper, UserAccessPort accounts) {
        this.mapper = mapper;
        this.accounts = accounts;
    }

    @Override public boolean supports(String type) { return TYPE.equals(type); }

    @Override @Transactional
    public Reference requirePublicReference(CurrentUser actor, String type, long id) {
        requireActor(actor);
        if (!supports(type) || id <= 0) throw invalid();
        // Retain a share lock until the caller's publication/follow transaction finishes.
        var row = mapper.lockPublicReference(id);
        if (row == null) throw new BusinessException("NOT_FOUND", "资源不存在", HttpStatus.NOT_FOUND);
        return reference(row);
    }

    @Override @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public ReferencePage searchPublic(CurrentUser actor, String type, String query, int page, int size) {
        requireActor(actor);
        if (!supports(type) || query == null || query.length() > 80 || page < 0 || size < 1 || size > 20) throw invalid();
        String q = query.strip();
        var items = mapper.searchPublicReferences(q, size, (long) page * size).stream().map(this::reference).toList();
        return new ReferencePage(items, page, size, mapper.countPublicReferences(q));
    }

    private Reference reference(AnimalMapper.ReferenceRow row) {
        String label = row.displayName() == null ? "" : row.displayName().strip();
        if (label.isBlank()) label = "动物 #" + row.id();
        if (label.length() > 120) {
            int end = Character.isHighSurrogate(label.charAt(119)) ? 119 : 120;
            label = label.substring(0, end);
        }
        return new Reference(TYPE, row.id(), row.id(), label);
    }

    private void requireActor(CurrentUser actor) {
        if (actor == null || !accounts.getAccess(actor.userId()).active()) {
            throw new BusinessException("UNAUTHENTICATED", "请先登录", HttpStatus.UNAUTHORIZED);
        }
    }

    private static BusinessException invalid() {
        return new BusinessException("VALIDATION_ERROR", "关联查询参数无效", HttpStatus.BAD_REQUEST);
    }
}
