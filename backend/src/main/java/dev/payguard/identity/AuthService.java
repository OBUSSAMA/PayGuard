package dev.payguard.identity;

import dev.payguard.common.ApiException;
import dev.payguard.common.Hashing;
import dev.payguard.identity.IdentityDtos.*;
import dev.payguard.security.JwtService;
import dev.payguard.security.Role;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {
    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository users;
    private final MerchantRepository merchants;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final AuditService audit;
    private final long refreshDays;

    public AuthService(UserRepository users, MerchantRepository merchants, RefreshTokenRepository refreshTokens,
                       PasswordEncoder encoder, JwtService jwt, AuditService audit,
                       @Value("${payguard.jwt.refresh-days}") long refreshDays) {
        this.users = users; this.merchants = merchants; this.refreshTokens = refreshTokens;
        this.encoder = encoder; this.jwt = jwt; this.audit = audit; this.refreshDays = refreshDays;
    }

    /** Creates a new merchant (SANDBOX) and its first user (MERCHANT_ADMIN). */
    @Transactional
    public AuthResponse register(RegisterRequest r) {
        if (users.existsByEmailIgnoreCase(r.email().trim())) throw ApiException.conflict("An account with this email already exists");
        Merchant m = new Merchant();
        m.setName(r.merchantName().trim());
        m = merchants.save(m);
        AppUser u = new AppUser();
        u.setMerchantId(m.getId());
        u.setEmail(r.email().trim().toLowerCase());
        u.setFullName(r.fullName().trim());
        u.setPasswordHash(encoder.encode(r.password()));
        u.setRole(Role.MERCHANT_ADMIN);
        u.setLastLoginAt(Instant.now());
        u = users.save(u);
        audit.record(m.getId(), u.getId(), u.getEmail(), u.getRole().name(), "MERCHANT_REGISTERED", "MERCHANT", m.getId(),
                "Merchant '" + m.getName() + "' created in SANDBOX");
        return issue(u, m);
    }

    // Not @Transactional on purpose: the LOGIN_FAILED audit row must survive the exception.
    public AuthResponse login(LoginRequest r) {
        AppUser u = users.findByEmailIgnoreCase(r.email().trim()).orElse(null);
        if (u == null || !u.isActive() || !encoder.matches(r.password(), u.getPasswordHash())) {
            audit.record(u == null ? null : u.getMerchantId(), u == null ? null : u.getId(), r.email().trim(), "ANONYMOUS",
                    "LOGIN_FAILED", "USER", u == null ? null : u.getId(), "Invalid credentials");
            throw ApiException.unauthorized("Invalid email or password");
        }
        u.setLastLoginAt(Instant.now());
        users.save(u);
        Merchant m = merchants.findById(u.getMerchantId()).orElseThrow();
        audit.record(m.getId(), u.getId(), u.getEmail(), u.getRole().name(), "LOGIN", "USER", u.getId(), "Signed in");
        return issue(u, m);
    }

    /** Rotating refresh: the old token is revoked and a new pair is issued. */
    public AuthResponse refresh(String raw) {
        RefreshToken t = refreshTokens.findByTokenHash(Hashing.sha256(raw))
                .filter(x -> !x.isRevoked() && x.getExpiresAt().isAfter(Instant.now()))
                .orElseThrow(() -> ApiException.unauthorized("Session expired, please sign in again"));
        AppUser u = users.findById(t.getUserId()).filter(AppUser::isActive)
                .orElseThrow(() -> ApiException.unauthorized("Account disabled"));
        t.setRevoked(true);
        refreshTokens.save(t);
        return issue(u, merchants.findById(u.getMerchantId()).orElseThrow());
    }

    public void logout(String raw) {
        refreshTokens.findByTokenHash(Hashing.sha256(raw)).ifPresent(t -> {
            t.setRevoked(true);
            refreshTokens.save(t);
            users.findById(t.getUserId()).ifPresent(u -> audit.record(u.getMerchantId(), u.getId(), u.getEmail(),
                    u.getRole().name(), "LOGOUT", "USER", u.getId(), "Signed out"));
        });
    }

    public UserProfile profile(AppUser u, Merchant m) {
        return new UserProfile(u.getId(), u.getEmail(), u.getFullName(), u.getRole(), m.getId(), m.shortId(),
                m.getName(), m.getEnvironment().name(), u.getLastLoginAt());
    }

    private AuthResponse issue(AppUser u, Merchant m) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        RefreshToken t = new RefreshToken();
        t.setUserId(u.getId());
        t.setTokenHash(Hashing.sha256(raw));
        t.setExpiresAt(Instant.now().plus(refreshDays, ChronoUnit.DAYS));
        refreshTokens.save(t);
        String access = jwt.createAccessToken(u.getId(), m.getId(), u.getRole(), u.getEmail(), u.getFullName());
        return new AuthResponse(access, raw, jwt.accessSeconds(), profile(u, m));
    }
}
