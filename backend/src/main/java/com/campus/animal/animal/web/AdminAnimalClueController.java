package com.campus.animal.animal.web;

import com.campus.animal.animal.application.*;
import com.campus.animal.support.api.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/animal-clues")
public class AdminAnimalClueController {
    private final AnimalClueApplicationService service;
    public AdminAnimalClueController(AnimalClueApplicationService service) { this.service=service; }
    @PostMapping("/{id}/approve")
    public ClueCommands.StatusResult approve(@AuthenticationPrincipal CurrentUser actor,@PathVariable long id,
            @Valid @RequestBody ClueCommands.Approve cmd,HttpServletRequest request) {
        return service.approve(actor,id,cmd,AnimalClueController.requestId(request));
    }
}
