package com.campus.animal.animal.application;

import com.campus.animal.animal.domain.*;
import com.campus.animal.animal.infrastructure.*;
import com.campus.animal.support.api.CurrentUser;
import com.campus.animal.support.web.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly=true)
public class AnimalClueQueryService {
    private final ClueMapper mapper;
    private final MyBatisClueRepository repository;
    public AnimalClueQueryService(ClueMapper mapper, MyBatisClueRepository repository) {
        this.mapper=mapper; this.repository=repository;
    }
    public AnimalPage<ClueResponse> list(CurrentUser actor, ClueView view, ClueStatus status, PageQuery page) {
        boolean admin=actor.hasRole("ADMIN");
        if (view == ClueView.PENDING_APPROVAL && !admin
                || view == ClueView.VERIFICATION && !admin && !actor.hasRole("VOLUNTEER"))
            throw new BusinessException("FORBIDDEN", "无权查看该队列", HttpStatus.FORBIDDEN);
        String filter=status == null ? null : status.name();
        var rows=mapper.list(actor.userId(),admin,view.name(),filter,page.ascending(),page.size(),page.offset());
        return new AnimalPage<>(rows.stream().map(repository::decode).map(ClueResponse::from).toList(),
                page.page(),page.size(),mapper.count(actor.userId(),admin,view.name(),filter));
    }
    public ClueResponse get(CurrentUser actor,long id) {
        return ClueResponse.from(requireVisible(actor,id));
    }

    public AnimalPage<ClueHistoryEntry> history(CurrentUser actor, long id, PageQuery page) {
        requireVisible(actor,id);
        var items=mapper.history(id,page.size(),page.offset());
        return new AnimalPage<>(items,page.page(),page.size(),mapper.historyCount(id));
    }

    private AnimalClue requireVisible(CurrentUser actor, long id) {
        AnimalClue c=repository.findById(id).orElseThrow(AnimalClueQueryService::missing);
        boolean reviewer=actor.hasRole("VOLUNTEER") && (
                c.reviewerId()!=null && c.reviewerId()==actor.userId()
                || c.status()==ClueStatus.PENDING_VERIFICATION && c.reviewerId()==null);
        if (c.reporterId()!=actor.userId() && !actor.hasRole("ADMIN") && !reviewer) throw missing();
        return c;
    }
    private static BusinessException missing() {
        return new BusinessException("NOT_FOUND","资源不存在",HttpStatus.NOT_FOUND);
    }
}
