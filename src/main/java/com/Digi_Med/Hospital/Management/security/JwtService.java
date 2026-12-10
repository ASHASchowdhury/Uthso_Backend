package com.Digi_Med.Hospital.Management.security;

import com.Digi_Med.Hospital.Management.config.AppProperties;
import com.Digi_Med.Hospital.Management.models.Role;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;

@Service
public class JwtService {

    private final SecretKey key;
    private final AppProperties.Jwt cfg;
    private final Clock clock;

    public JwtService(AppProperties props, Clock clock) {
        this.cfg = props.jwt();
        byte[] secret = cfg.secret().getBytes(StandardCharsets.UTF_8);
        if (secret.length < 32) {
            throw new IllegalStateException("utsho.jwt.secret must be at least 32 bytes");
        }
        this.key = Keys.hmacShaKeyFor(secret);
        this.clock = clock;
    }

    public String issue(AppUserPrincipal user) {
        Instant now = clock.instant();
        return Jwts.builder()
                .issuer(cfg.issuer())
                .subject(String.valueOf(user.id()))
                .claim("email", user.email())
                .claim("name", user.fullName())
                .claim("role", user.role().name())
                .claim("doctorId", user.doctorId())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(cfg.ttl())))
                .signWith(key)
                .compact();
    }

    public long ttlSeconds() {
        return cfg.ttl().toSeconds();
    }

    public Optional<AppUserPrincipal> parse(String token) {
        try {
            Claims c = Jwts.parser().verifyWith(key).requireIssuer(cfg.issuer())
                    .clock(() -> Date.from(clock.instant())).build()
                    .parseSignedClaims(token).getPayload();
            Number doctorId = c.get("doctorId", Number.class);
            return Optional.of(new AppUserPrincipal(Long.valueOf(c.getSubject()), c.get("email", String.class),
                    c.get("name", String.class), Role.valueOf(c.get("role", String.class)),
                    doctorId == null ? null : doctorId.longValue(), "", true));
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
