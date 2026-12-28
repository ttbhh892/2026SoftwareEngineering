package com.campus.animal.auth;

import com.campus.animal.auth.UserAdministrationService.*;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/users")
class AdminUsersController {
    private final UserAdministrationService users;

    AdminUsersController(UserAdministrationService users) {
        this.users = users;
    }

    @GetMapping
    Page<Account> accounts(@RequestParam(defaultValue="") String keyword,
            @RequestParam(defaultValue="") String status, @RequestParam(defaultValue="0") int page,
            @RequestParam(defaultValue="20") int size) {
        return users.accounts(keyword.strip(), status, page, size);
    }

    @GetMapping("/{id}/history")
    Page<Entry> history(@PathVariable long id, @RequestParam(defaultValue="0") int page,
            @RequestParam(defaultValue="20") int size) {
        return users.history(id, page, size);
    }

    @PostMapping("/{id}/disable")
    Result disable(@PathVariable long id, @Valid @RequestBody Command command,
            Authentication authentication, @RequestAttribute String requestId) {
        return users.change(authentication, id, command, true, requestId);
    }

    @PostMapping("/{id}/restore")
    Result restore(@PathVariable long id, @Valid @RequestBody Command command,
            Authentication authentication, @RequestAttribute String requestId) {
        return users.change(authentication, id, command, false, requestId);
    }
}
