package com.campus.animal.community;

import com.campus.animal.community.api.CommunityReferencePort;
import com.campus.animal.community.api.CommunityReferencePort.*;
import com.campus.animal.support.api.CurrentUser;
import com.campus.animal.support.web.BusinessException;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class CommunityReferences {
    private final ObjectProvider<CommunityReferencePort> ports;
    public CommunityReferences(ObjectProvider<CommunityReferencePort> ports) { this.ports = ports; }
    public List<String> availableTypes() {
        return List.of("ANIMAL", "RESCUE", "ADOPTION").stream().filter(t -> ports.orderedStream().filter(p -> p.supports(t)).count() == 1).toList();
    }
    private CommunityReferencePort port(String type) {
        if (!Set.of("ANIMAL", "RESCUE", "ADOPTION").contains(type)) throw invalid("关联类型无效");
        var supported = ports.orderedStream().filter(p -> p.supports(type)).toList();
        if (supported.size() != 1) throw new BusinessException("REFERENCE_SERVICE_UNAVAILABLE", "关联对象服务尚未接通", HttpStatus.SERVICE_UNAVAILABLE);
        return supported.get(0);
    }
    public Reference require(CurrentUser actor, String type, long id) {
        if (id <= 0) throw invalid("关联编号无效");
        return validate(port(type).requirePublicReference(actor, type, id), type, id);
    }
    public ReferencePage search(CurrentUser actor, String type, String query, int page, int size) {
        if (actor == null) throw new BusinessException("UNAUTHENTICATED", "请先登录", HttpStatus.UNAUTHORIZED);
        if (query == null || query.length() > 80 || page < 0 || size < 1 || size > 20) throw invalid("关联查询参数无效");
        var result = port(type).searchPublic(actor, type, query.strip(), page, size);
        if (result == null || result.items() == null || result.page()!=page || result.size()!=size || result.total()<0 || result.items().size()>size)
            throw unavailable();
        result.items().forEach(r -> validate(r, type, r == null ? -1 : r.id()));
        return result;
    }
    private Reference validate(Reference r, String type, long id) {
        if (r==null || !type.equals(r.type()) || r.id()!=id || r.id()<=0 || r.animalId()<=0 || r.label()==null || r.label().isBlank() || r.label().length()>120
                || (type.equals("ANIMAL") && r.animalId()!=r.id())) throw unavailable();
        return r;
    }
    private static BusinessException unavailable() { return new BusinessException("REFERENCE_SERVICE_UNAVAILABLE", "关联服务返回无效结果", HttpStatus.SERVICE_UNAVAILABLE); }
    private static BusinessException invalid(String message) { return new BusinessException("VALIDATION_ERROR", message, HttpStatus.BAD_REQUEST); }
}
