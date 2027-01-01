package com.campus.animal.rescue.infrastructure;
import com.campus.animal.rescue.application.RescueService;
import com.campus.animal.support.api.*;
import org.springframework.stereotype.Component;
@Component
public class RescueMediaVisibility implements MediaVisibilityPort {
    private final RescueRepository repository; private final RescueService service;
    public RescueMediaVisibility(RescueRepository repository,RescueService service) { this.repository=repository; this.service=service; }
    public boolean canReadPublic(String type,long id) { return false; }
    public boolean canReadAuthenticated(CurrentUser actor,String type,long id) {
        return "RESCUE_CLUE".equals(type) && repository.find(id,false).map(c->service.canRead(actor,c)).orElse(false);
    }
}
