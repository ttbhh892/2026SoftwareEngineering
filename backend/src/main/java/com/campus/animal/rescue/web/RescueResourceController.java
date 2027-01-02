package com.campus.animal.rescue.web;

import com.campus.animal.rescue.application.RescueCommands;
import com.campus.animal.rescue.application.RescueResourceService;
import com.campus.animal.support.api.CurrentUser;
import com.campus.animal.support.web.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class RescueResourceController {
    private final RescueResourceService service;

    public RescueResourceController(RescueResourceService service) { this.service = service; }

    @GetMapping("/rescue-cases/{id}/resources")
    public Map<String,Object> list(@AuthenticationPrincipal CurrentUser actor, @PathVariable long id,
            @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="20") int size) {
        return service.list(actor,id,page,size);
    }

    @PostMapping("/rescue-cases/{id}/resources")
    @ResponseStatus(HttpStatus.CREATED)
    public RescueCommands.Ref apply(@AuthenticationPrincipal CurrentUser actor, @PathVariable long id,
            @RequestHeader(value="Idempotency-Key", required=false) String key,
            @Valid @RequestBody RescueResourceService.Apply input, HttpServletRequest request) {
        return service.apply(actor,id,input,key,rid(request));
    }

    @GetMapping("/rescue-resources/{id}")
    public Map<String,Object> detail(@AuthenticationPrincipal CurrentUser actor, @PathVariable long id) {
        return service.detail(actor,id);
    }

    @PostMapping("/rescue-resources/{id}/review")
    public RescueCommands.Status review(@AuthenticationPrincipal CurrentUser actor, @PathVariable long id,
            @Valid @RequestBody RescueResourceService.Review input, HttpServletRequest request) {
        return service.review(actor,id,input,rid(request));
    }

    @PostMapping("/rescue-resources/{id}/usage")
    public RescueCommands.Status usage(@AuthenticationPrincipal CurrentUser actor, @PathVariable long id,
            @Valid @RequestBody RescueResourceService.Usage input, HttpServletRequest request) {
        return service.usage(actor,id,input,rid(request));
    }

    @PostMapping("/rescue-resources/{id}/close")
    public RescueCommands.Status close(@AuthenticationPrincipal CurrentUser actor, @PathVariable long id,
            @Valid @RequestBody RescueResourceService.Close input, HttpServletRequest request) {
        return service.close(actor,id,input,rid(request));
    }

    private static String rid(HttpServletRequest request) { return (String)request.getAttribute(RequestIdFilter.ATTRIBUTE_NAME); }
}
