package com.campus.animal.animal.infrastructure;
import com.campus.animal.animal.api.RescueAnimalPort;
import com.campus.animal.animal.domain.*;
import com.campus.animal.support.api.CurrentUser;
import com.campus.animal.support.web.BusinessException;
import java.time.Instant;
import java.util.function.LongSupplier;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.*;
@Component
@Transactional(propagation=Propagation.MANDATORY)
public class RescueAnimalAdapter implements RescueAnimalPort {
    private final AnimalRepository animals; private final LongSupplier ids;
    public RescueAnimalAdapter(AnimalRepository animals,@Qualifier("animalIds") LongSupplier ids) { this.animals=animals; this.ids=ids; }
    public long requireAvailable(long id) {
        var animal=animals.lockById(id).orElseThrow(()->invalid());
        if(!animal.status().isPublic()) throw invalid();
        return animal.id();
    }
    public long create(CurrentUser actor,long areaId,String species,String appearance,String name) {
        if(!actor.hasRole("VOLUNTEER") && !actor.hasRole("ADMIN")) throw new BusinessException("FORBIDDEN","无权建档",HttpStatus.FORBIDDEN);
        Species kind;
        try { kind=Species.valueOf(species); } catch(Exception e) { throw invalid(); }
        long id=ids.getAsLong(); var now=Instant.now();
        animals.insert(new Animal(id,areaId,name,kind,appearance,AnimalStatus.RESCUING,0,now,now)); return id;
    }
    private static BusinessException invalid() { return new BusinessException("INVALID_ANIMAL","动物不存在、不可用或种类无效",HttpStatus.UNPROCESSABLE_ENTITY); }
}
