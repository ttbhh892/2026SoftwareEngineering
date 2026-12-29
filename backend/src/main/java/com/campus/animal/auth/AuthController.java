package com.campus.animal.auth;

import com.campus.animal.support.api.CurrentUser;
import com.campus.animal.support.web.BusinessException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private final IdentityMapper users;
    private final JdbcTemplate db;
    private final PasswordEncoder passwords;
    private final JwtEncoder encoder;
    private final LoginLimit limit;
    private final String dummy;
    private final SecureRandom random = new SecureRandom();

    AuthController(IdentityMapper users, JdbcTemplate db, PasswordEncoder passwords, JwtEncoder encoder,
            LoginLimit limit) {
        this.users = users;
        this.db = db;
        this.passwords = passwords;
        this.encoder = encoder;
        this.limit = limit;
        this.dummy = passwords.encode(UUID.randomUUID().toString());
    }

    record Registration(@NotBlank @Size(min=4,max=40) String username,
            @NotBlank @Size(min=8,max=72) String password, @NotBlank @Size(max=40) String nickname) {}
    record Login(@NotBlank @Size(max=40) String username, @NotBlank @Size(max=72) String password) {}
    record Refresh(@NotBlank @Size(max=128) String refreshToken) {}
    record User(long id, String username, String nickname, String status) {}
    record Tokens(String accessToken, int expiresIn, String refreshToken) {}

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public User register(@Valid @RequestBody Registration data) {
        if (!data.username.equals(data.username.strip()) || data.password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BusinessException("INVALID_REQUEST", "用户名首尾不能含空白，密码最多72字节", HttpStatus.BAD_REQUEST);
        }
        long id = Ids.next();
        try {
            users.register(id, data.username, passwords.encode(data.password), data.nickname);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException("USERNAME_EXISTS", "用户名已存在", HttpStatus.CONFLICT);
        }
        if (users.grant(id, "USER") != 1) throw new IllegalStateException("Missing USER role");
        return new User(id, data.username, data.nickname, "ACTIVE");
    }

    @PostMapping("/login")
    @Transactional
    public Tokens login(@Valid @RequestBody Login login, HttpServletRequest request) {
        limit.check(request.getRemoteAddr());
        var account = users.find(login.username);
        if (login.password.getBytes(StandardCharsets.UTF_8).length > 72
                || !passwords.matches(login.password, account == null ? dummy : account.passwordHash())
                || account == null || !"ACTIVE".equals(account.status())) {
            throw unauthorized();
        }
        return issue(account.id());
    }

    @PostMapping("/refresh")
    @Transactional
    public Tokens refresh(@Valid @RequestBody Refresh refresh) {
        String hash = digest(refresh.refreshToken);
        var owners = db.queryForList("SELECT user_id FROM auth_sessions WHERE refresh_hash=?", Long.class, hash);
        if (owners.isEmpty()) throw unauthorized();
        db.queryForObject("SELECT id FROM users WHERE id=? FOR UPDATE", Long.class, owners.get(0));
        var ids = db.queryForList("""
                SELECT s.user_id FROM auth_sessions s JOIN users u ON u.id=s.user_id
                WHERE s.refresh_hash=? AND s.expires_at>CURRENT_TIMESTAMP AND u.status='ACTIVE' FOR UPDATE
                """, Long.class, hash);
        if (ids.isEmpty() || db.update("DELETE FROM auth_sessions WHERE refresh_hash=?", hash) != 1) {
            throw unauthorized();
        }
        return issue(ids.get(0));
    }

    @GetMapping("/me")
    public CurrentUser me(@AuthenticationPrincipal CurrentUser user) {
        return user;
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(Authentication authentication) {
        db.update("DELETE FROM auth_sessions WHERE session_id=?", authentication.getDetails());
    }

    private Tokens issue(long id) {
        String sid = UUID.randomUUID().toString();
        var now = Instant.now();
        var claims = JwtClaimsSet.builder().issuer("campus-core").subject(Long.toString(id))
                .issuedAt(now).expiresAt(now.plusSeconds(1800)).claim("sid", sid).build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        String access = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String refresh = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        db.update("INSERT INTO auth_sessions(session_id,user_id,refresh_hash,expires_at) VALUES(?,?,?,?)",
                sid, id, digest(refresh), Timestamp.from(now.plusSeconds(604800)));
        return new Tokens(access, 1800, refresh);
    }

    private String digest(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private BusinessException unauthorized() {
        return new BusinessException("UNAUTHENTICATED", "凭证无效或已失效", HttpStatus.UNAUTHORIZED);
    }
}
