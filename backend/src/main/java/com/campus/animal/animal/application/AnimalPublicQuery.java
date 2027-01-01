package com.campus.animal.animal.application;

import com.campus.animal.animal.api.PublicAnimalReferenceQuery;
import com.campus.animal.animal.domain.AnimalStatus;
import com.campus.animal.animal.infrastructure.AnimalMapper;
import com.campus.animal.support.web.BusinessException;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class AnimalPublicQuery implements PublicAnimalReferenceQuery {
    private final AnimalMapper mapper;
    public AnimalPublicQuery(AnimalMapper mapper) { this.mapper = mapper; }
    public AnimalPage<PublicAnimal> list(PageQuery page, AnimalStatus status) {
        return new AnimalPage<>(mapper.listPublic(status, page.ascending(), page.size(), page.offset()),
                page.page(), page.size(), mapper.countPublic(status));
    }
    public PublicAnimal get(long id) {
        var animal = mapper.getPublic(id);
        if (animal == null) throw new BusinessException("NOT_FOUND", "资源不存在", HttpStatus.NOT_FOUND);
        return animal;
    }

    @Override public Set<Long> publicIds(Collection<Long> animalIds) {
        if (animalIds.isEmpty()) return Set.of();
        return Set.copyOf(mapper.findPublicIds(List.copyOf(animalIds)));
    }

    @Override @Transactional
    public boolean lockPublic(long animalId) {
        return mapper.lockPublicReference(animalId) != null;
    }
}
