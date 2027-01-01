package com.campus.animal.rescue.web;
import com.campus.animal.rescue.application.*;
import com.campus.animal.support.api.CurrentUser;
import com.campus.animal.support.web.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import static com.campus.animal.rescue.application.RescueCommands.*;
@RestController
@RequestMapping("/api/v1")
public class RescueController {
    private final RescueService service;
    public RescueController(RescueService service) { this.service=service; }
    private String rid(HttpServletRequest r) { return (String)r.getAttribute(RequestIdFilter.ATTRIBUTE_NAME); }
    @PostMapping("/rescue-clues") @ResponseStatus(HttpStatus.CREATED)
    public Ref submit(@AuthenticationPrincipal CurrentUser actor,@Valid @RequestBody Submit cmd,@RequestHeader(value="Idempotency-Key",required=false) String key,HttpServletRequest r) { return service.submit(actor,cmd,key,rid(r)); }
    @GetMapping("/rescue-clues")
    public Map<String,Object> clues(@AuthenticationPrincipal CurrentUser actor,@RequestParam(defaultValue="MINE") String view,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) { return service.listClues(actor,view,page,size); }
    @GetMapping("/rescue-clues/{id}")
    public Map<String,Object> clue(@AuthenticationPrincipal CurrentUser actor,@PathVariable long id) { return service.clue(actor,id); }
    @PostMapping("/rescue-clues/{id}/verify")
    public Status verify(@AuthenticationPrincipal CurrentUser actor,@PathVariable long id,@Valid @RequestBody Verify cmd,HttpServletRequest r) { return service.verify(actor,id,cmd,rid(r)); }
    @PostMapping("/rescue-clues/{id}/assess")
    public Status assess(@AuthenticationPrincipal CurrentUser actor,@PathVariable long id,@Valid @RequestBody Assess cmd,HttpServletRequest r) { return service.assess(actor,id,cmd,rid(r)); }
    @PostMapping("/rescue-clues/{id}/convert-to-case") @ResponseStatus(HttpStatus.CREATED)
    public Ref convert(@AuthenticationPrincipal CurrentUser actor,@PathVariable long id,@Valid @RequestBody Convert cmd,HttpServletRequest r) { return service.convert(actor,id,cmd,rid(r)); }
    @PostMapping("/rescue-cases") @ResponseStatus(HttpStatus.CREATED)
    public Ref create(@AuthenticationPrincipal CurrentUser actor,@Valid @RequestBody CreateCase cmd,@RequestHeader(value="Idempotency-Key",required=false) String key,HttpServletRequest r) { return service.createCase(actor,cmd,key,rid(r)); }
    @GetMapping("/rescue-cases")
    public Map<String,Object> cases(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,@RequestParam(required=false) String status) { return service.listCases(page,size,status); }
    @GetMapping("/rescue-cases/{id}")
    public Map<String,Object> detail(@AuthenticationPrincipal CurrentUser actor,@PathVariable long id) { return service.caseDetail(actor,id); }
}
