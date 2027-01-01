package com.campus.animal.rescue.infrastructure;

import com.campus.animal.animal.api.PublicAnimalReferenceQuery;
import com.campus.animal.auth.api.UserAccessPort;
import com.campus.animal.community.api.CommunityReferencePort;
import com.campus.animal.rescue.domain.RescueCaseStatus;
import com.campus.animal.support.api.CurrentUser;
import com.campus.animal.support.web.BusinessException;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** #77: public rescue-event reference options. Private source/assessment fields are never selected. */
@Component
public class RescueCommunityReferenceAdapter implements CommunityReferencePort {
    private static final String TYPE = "RESCUE";
    private static final int BATCH = 200;
    private static final String ALLOWED = Arrays.stream(RescueCaseStatus.values())
            .filter(RescueCaseStatus::isCommunityReferenceable).map(s -> "'" + s.name() + "'")
            .collect(Collectors.joining(","));
    private static final String COLUMNS = "id,animal_id,status";
    private static final String QUERY = "(?='' OR LOCATE(?, CONCAT('救助事件 #',id))>0"
            + " OR LOCATE(?,CAST(animal_id AS CHAR))>0 OR LOCATE(?,status)>0)";
    private final RescueRepository repo;
    private final PublicAnimalReferenceQuery animals;
    private final UserAccessPort accounts;

    public RescueCommunityReferenceAdapter(RescueRepository repo, PublicAnimalReferenceQuery animals, UserAccessPort accounts) {
        this.repo = repo;
        this.animals = animals;
        this.accounts = accounts;
    }

    @Override public boolean supports(String type) { return TYPE.equals(type); }

    @Override @Transactional
    public Reference requirePublicReference(CurrentUser actor, String type, long id) {
        requireActor(actor);
        if (!supports(type) || id <= 0) throw invalid();
        var row = repo.jdbc().query("SELECT " + COLUMNS + " FROM rescue_cases WHERE id=? FOR SHARE",
                (rs,n) -> new Row(rs.getLong(1),rs.getLong(2),RescueCaseStatus.valueOf(rs.getString(3))), id)
                .stream().findFirst().orElseThrow(RescueCommunityReferenceAdapter::missing);
        // The animal domain remains the sole authority on animal visibility. Never join its tables.
        if (!animals.lockPublic(row.animalId())) throw missing();
        if (!row.status().isCommunityReferenceable()) {
            throw new BusinessException("REFERENCE_FORBIDDEN", "不可公开引用该救助事件", HttpStatus.FORBIDDEN);
        }
        return reference(row);
    }

    @Override @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public ReferencePage searchPublic(CurrentUser actor, String type, String query, int page, int size) {
        requireActor(actor);
        if (!supports(type) || query == null || query.length()>80 || page<0 || size<1 || size>20) throw invalid();
        String q = query.strip();
        long start = (long) page * size;
        long total = 0;
        List<Reference> items = new ArrayList<>(size);
        // Walk bounded batches in deterministic ID order, then apply animal visibility BEFORE
        // counting/paging. The snapshot guarantees identical filtering for total and items.
        Long last = null;
        while (true) {
            String sql = "SELECT " + COLUMNS + " FROM rescue_cases WHERE status IN (" + ALLOWED + ") AND " + QUERY
                    + (last == null ? "" : " AND id < ?") + " ORDER BY id DESC LIMIT ?";
            var args = new ArrayList<Object>(Arrays.asList(q,q,q,q));
            if (last != null) args.add(last);
            args.add(BATCH);
            var rows = repo.jdbc().query(sql,(rs,n) -> new Row(rs.getLong(1),rs.getLong(2),RescueCaseStatus.valueOf(rs.getString(3))),args.toArray());
            if (rows.isEmpty()) break;
            var publicIds = animals.publicIds(rows.stream().map(Row::animalId).distinct().toList());
            for (Row row : rows) {
                if (!publicIds.contains(row.animalId())) continue;
                if (total >= start && items.size() < size) items.add(reference(row));
                total++;
            }
            last = rows.get(rows.size()-1).id();
            if (rows.size() < BATCH) break;
        }
        return new ReferencePage(List.copyOf(items),page,size,total);
    }

    private record Row(long id, long animalId, RescueCaseStatus status) {}
    private Reference reference(Row row) { return new Reference(TYPE,row.id(),row.animalId(),"救助事件 #"+row.id()); }
    private void requireActor(CurrentUser actor) {
        if (actor == null || !accounts.getAccess(actor.userId()).active()) {
            throw new BusinessException("UNAUTHENTICATED", "请先登录", HttpStatus.UNAUTHORIZED);
        }
    }
    private static BusinessException invalid() { return new BusinessException("VALIDATION_ERROR","关联查询参数无效",HttpStatus.BAD_REQUEST); }
    private static BusinessException missing() { return new BusinessException("NOT_FOUND","资源不存在",HttpStatus.NOT_FOUND); }
}
