package com.campus.animal.auth.infrastructure;

import com.campus.animal.auth.SessionIdentity;
import com.campus.animal.support.web.ErrorResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfiguration {
    @Bean
    SecretKey signingKey(@Value("${JWT_SIGNING_KEY:}") String value) throws NoSuchAlgorithmException {
        if (value.isEmpty()) {
            // Single-process development only. Restart invalidates access tokens.
            return KeyGenerator.getInstance("HmacSHA256").generateKey();
        }
        byte[] key = value.getBytes(StandardCharsets.UTF_8);
        if (key.length < 32 || value.startsWith("replace-with-")) {
            throw new IllegalArgumentException("Invalid JWT_SIGNING_KEY");
        }
        return new SecretKeySpec(key, "HmacSHA256");
    }

    @Bean
    JwtEncoder encoder(SecretKey key) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(key));
    }

    @Bean
    JwtDecoder decoder(SecretKey key) {
        var decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer("campus-core"));
        return decoder;
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, SessionIdentity identity, ObjectMapper json)
            throws Exception {
        return http.csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health/**", "/actuator/info").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/register", "/api/v1/auth/login",
                                "/api/v1/auth/refresh").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/animals", "/api/v1/animals/{id}",
                                "/api/v1/activity-areas", "/api/v1/rescue-cases", "/api/v1/rescue-cases/{id}").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/media/{id}").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/community/posts", "/api/v1/community/posts/{id}",
                                "/api/v1/community/posts/capabilities").permitAll()
                        .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .oauth2ResourceServer(server -> server.jwt(jwt -> jwt.jwtAuthenticationConverter(identity))
                        .authenticationEntryPoint((req, res, ex) -> error(json, res, 401)))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((req, res, ex) -> error(json, res, 401))
                        .accessDeniedHandler((req, res, ex) -> error(json, res, 403)))
                .logout(logout -> logout.disable())
                .build();
    }

    private void error(ObjectMapper json, HttpServletResponse res, int status) throws IOException {
        res.setStatus(status);
        res.setContentType("application/json");
        json.writeValue(res.getOutputStream(), new ErrorResponse(status == 401 ? "UNAUTHENTICATED" : "FORBIDDEN",
                status == 401 ? "请重新登录" : "权限不足", res.getHeader("X-Request-Id"), List.of()));
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
