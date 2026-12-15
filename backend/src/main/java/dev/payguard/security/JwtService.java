package dev.payguard.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** Creates and verifies short-lived access tokens (HS256). Identity claims: user, merchant (tenant), role. */
@Service
public class JwtService {
    private final SecretKey key;
    private final long accessMinutes;

    public JwtService(@Value("${payguard.jwt.secret}") String secret, @Value("${payguard.jwt.access-minutes}") long accessMinutes) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.accessMinutes = accessMinutes;
    }

    public long accessSeconds() { return accessMinutes * 60; }

    public String createAccessToken(UUID userId, UUID merchantId, Role role, String email, String name) {
        long now = System.currentTimeMillis();
        return Jwts.builder()
                .subject(userId.toString())
                .claim("mid", merchantId.toString())
                .claim("role", role.name())
                .claim("email", email)
                .claim("name", name)
                .issuedAt(new Date(now))
                .expiration(new Date(now + accessSeconds() * 1000))
                .signWith(key)
                .compact();
    }

    public AuthPrincipal parse(String token) {
        Claims c = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
        return new AuthPrincipal(UUID.fromString(c.getSubject()), UUID.fromString(c.get("mid", String.class)),
                Role.valueOf(c.get("role", String.class)), c.get("email", String.class), c.get("name", String.class));
    }
}
