package com.campus.animal.animal.web;

import com.campus.animal.animal.application.*;
import com.campus.animal.animal.domain.ClueStatus;
import com.campus.animal.support.api.CurrentUser;
import com.campus.animal.support.web.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/animal-clues")
public class AnimalClueController {
    private final AnimalClueApplicationService service;
    private final AnimalClueQueryService query;
    public AnimalClueController(AnimalClueApplicationService service,AnimalClueQueryService query) {
        this.service=service; this.query=query;
    }
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ClueCommands.ResourceRef create(@AuthenticationPrincipal CurrentUser actor,
            @Valid @RequestBody ClueCommands.Create cmd,
            @RequestHeader(value="Idempotency-Key",required=false) String key,HttpServletRequest request) {
        return service.create(actor,cmd,key,requestId(request));
    }
    @GetMapping
    public AnimalPage<ClueResponse> list(@AuthenticationPrincipal CurrentUser actor,
            @RequestParam(defaultValue="MINE") ClueView view,@RequestParam(required=false) ClueStatus status,
            @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,
            @RequestParam(defaultValue="createdAt,desc") String sort) {
        return query.list(actor,view,status,PageQuery.of(page,size,sort));
    }
    @GetMapping("/{id}")
    public ClueResponse get(@AuthenticationPrincipal CurrentUser actor,@PathVariable long id) { return query.get(actor,id); }
    @GetMapping("/{id}/history")
    public AnimalPage<ClueHistoryEntry> history(@AuthenticationPrincipal CurrentUser actor,@PathVariable long id,
            @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) {
        return query.history(actor,id,PageQuery.of(page,size,"createdAt,asc"));
    }

    @PostMapping("/{id}/review")
    public ClueCommands.StatusResult review(@AuthenticationPrincipal CurrentUser actor,@PathVariable long id,
            @Valid @RequestBody ClueCommands.Review cmd,HttpServletRequest request) {
        return service.review(actor,id,cmd,requestId(request));
    }
    static String requestId(HttpServletRequest r) { return (String)r.getAttribute(RequestIdFilter.ATTRIBUTE_NAME); }
}
