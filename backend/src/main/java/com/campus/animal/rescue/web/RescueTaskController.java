package com.campus.animal.rescue.web;

import com.campus.animal.rescue.application.RescueCommands;
import com.campus.animal.rescue.application.RescueTaskService;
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
public class RescueTaskController {
    private final RescueTaskService service;
    public RescueTaskController(RescueTaskService service) { this.service = service; }

    @PostMapping("/rescue-cases/{id}/tasks")
    @ResponseStatus(HttpStatus.CREATED)
    public RescueCommands.Ref create(@AuthenticationPrincipal CurrentUser actor, @PathVariable long id,
            @Valid @RequestBody RescueTaskService.Create cmd, HttpServletRequest request) {
        return service.create(actor,id,cmd,rid(request));
    }

    @GetMapping("/rescue-cases/{id}/tasks")
    public Map<String,Object> list(@AuthenticationPrincipal CurrentUser actor, @PathVariable long id,
            @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="20") int size,
            @RequestParam(required=false) RescueTaskService.TaskStatus status, @RequestParam(defaultValue="false") boolean mine) {
        return service.list(actor,id,page,size,status,mine);
    }

    @GetMapping("/rescue-tasks/{id}")
    public Map<String,Object> detail(@AuthenticationPrincipal CurrentUser actor, @PathVariable long id) {
        return service.detail(actor,id);
    }

    @PostMapping("/rescue-tasks/{id}/join")
    public RescueCommands.Status join(@AuthenticationPrincipal CurrentUser actor, @PathVariable long id, HttpServletRequest request) {
        return service.join(actor,id,rid(request));
    }

    @PostMapping("/rescue-tasks/{id}/leave")
    public RescueCommands.Status leave(@AuthenticationPrincipal CurrentUser actor, @PathVariable long id,
            @Valid @RequestBody RescueTaskService.Leave cmd, HttpServletRequest request) {
        return service.leave(actor,id,cmd,rid(request));
    }

    @PostMapping("/rescue-tasks/{id}/assign")
    public RescueCommands.Status assign(@AuthenticationPrincipal CurrentUser actor, @PathVariable long id,
            @Valid @RequestBody RescueTaskService.Assign cmd, HttpServletRequest request) {
        return service.assign(actor,id,cmd,rid(request));
    }

    @PostMapping("/rescue-tasks/{id}/start")
    public RescueCommands.Status start(@AuthenticationPrincipal CurrentUser actor, @PathVariable long id,
            @Valid @RequestBody RescueTaskService.Leave cmd, HttpServletRequest request) {
        return service.begin(actor,id,cmd,false,rid(request));
    }

    @PostMapping("/rescue-tasks/{id}/resume")
    public RescueCommands.Status resume(@AuthenticationPrincipal CurrentUser actor, @PathVariable long id,
            @Valid @RequestBody RescueTaskService.Leave cmd, HttpServletRequest request) {
        return service.begin(actor,id,cmd,true,rid(request));
    }

    @PostMapping("/rescue-tasks/{id}/pause")
    public RescueCommands.Status pause(@AuthenticationPrincipal CurrentUser actor, @PathVariable long id,
            @Valid @RequestBody RescueTaskService.Leave cmd, HttpServletRequest request) {
        return service.pause(actor,id,cmd,rid(request));
    }

    @PostMapping("/admin/rescue-tasks/{id}/cancel")
    public RescueCommands.Status cancel(@AuthenticationPrincipal CurrentUser actor, @PathVariable long id,
            @Valid @RequestBody RescueTaskService.Leave cmd, HttpServletRequest request) {
        return service.cancel(actor,id,cmd,rid(request));
    }

    private String rid(HttpServletRequest request) { return (String)request.getAttribute(RequestIdFilter.ATTRIBUTE_NAME); }
}
