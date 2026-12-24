package com.campus.animal.auth;

import com.campus.animal.support.api.CurrentUser;
import java.time.Instant;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.stereotype.Component;

@Component
public class SessionIdentity implements Converter<Jwt, AbstractAuthenticationToken> {
    private final IdentityMapper identities;

    SessionIdentity(IdentityMapper identities) {
        this.identities = identities;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        if (jwt.getExpiresAt() == null || !jwt.getExpiresAt().isAfter(Instant.now())) {
            throw new InvalidBearerTokenException("Expired token");
        }
        String session = jwt.getClaimAsString("sid");
        if (session == null || jwt.getSubject() == null || !jwt.getSubject().matches("[1-9][0-9]{0,17}")) {
            throw new InvalidBearerTokenException("Missing session identity");
        }
        long id = Long.parseLong(jwt.getSubject());
        var roles = identities.roles(id, session);
        if (roles.isEmpty()) {
            throw new InvalidBearerTokenException("Inactive session");
        }
        var token = UsernamePasswordAuthenticationToken.authenticated(new CurrentUser(id, roles), null,
                roles.stream().map(role -> new SimpleGrantedAuthority("ROLE_" + role)).toList());
        token.setDetails(session);
        return token;
    }
}
