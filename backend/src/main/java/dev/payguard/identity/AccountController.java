package dev.payguard.identity;

import dev.payguard.common.ApiException;
import dev.payguard.common.Hashing;
import dev.payguard.common.PageResponse;
import dev.payguard.identity.IdentityDtos.*;
import dev.payguard.security.AuthPrincipal;
import dev.payguard.security.CurrentUser;
import dev.payguard.security.Role;
import jakarta.persistence.criteria.Predicate;
import jakarta.validation.Valid;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** Profile, merchant settings, team (RBAC), API keys and the audit trail. */
@RestController
@RequestMapping("/api")
public class AccountController {
    private static final String ADMINS = "hasAnyRole('MERCHANT_ADMIN','PLATFORM_ADMIN')";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository users;
    private final MerchantRepository merchants;
    private final ApiKeyRepository apiKeys;
    private final AuditLogRepository auditLogs;
    private final AuthService auth;
    private final AuditService audit;
    private final PasswordEncoder encoder;

    public AccountController(UserRepository users, MerchantRepository merchants, ApiKeyRepository apiKeys,
                             AuditLogRepository auditLogs, AuthService auth, AuditService audit, PasswordEncoder encoder) {
        this.users = users; this.merchants = merchants; this.apiKeys = apiKeys;
        this.auditLogs = auditLogs; this.auth = auth; this.audit = audit; this.encoder = encoder;
    }

    // ---------- who am I ----------
    @GetMapping("/users/me")
    public UserProfile me() {
        AuthPrincipal p = CurrentUser.get();
        AppUser u = users.findById(p.userId()).orElseThrow(() -> ApiException.unauthorized("Unknown user"));
        return auth.profile(u, merchant(p));
    }

    @GetMapping("/merchants/me")
    public MerchantView merchantMe() {
        AuthPrincipal p = CurrentUser.get();
        Merchant m = merchant(p);
        return new MerchantView(m.getId(), m.shortId(), m.getName(), m.getEnvironment().name(), m.getWebhookUrl(),
                m.getCreatedAt(), users.countByMerchantId(m.getId()));
    }

    @PutMapping("/merchants/me/webhook")
    @PreAuthorize(ADMINS)
    public MerchantView setWebhook(@Valid @RequestBody WebhookRequest r) {
        Merchant m = merchant(CurrentUser.get());
        m.setWebhookUrl(r.webhookUrl() == null || r.webhookUrl().isBlank() ? null : r.webhookUrl());
        merchants.save(m);
        audit.log("WEBHOOK_URL_UPDATED", "MERCHANT", m.getId(), "Webhook endpoint set to " + m.getWebhookUrl());
        return merchantMe();
    }

    // ---------- team / RBAC ----------
    @GetMapping("/users")
    @PreAuthorize(ADMINS + " or hasRole('SUPPORT')")
    public List<TeamMember> team() {
        return users.findByMerchantIdOrderByCreatedAtAsc(CurrentUser.get().merchantId()).stream().map(AccountController::member).toList();
    }

    @PostMapping("/users")
    @PreAuthorize(ADMINS)
    @ResponseStatus(HttpStatus.CREATED)
    public TeamMember createUser(@Valid @RequestBody CreateUserRequest r) {
        AuthPrincipal me = CurrentUser.get();
        guardRole(me, r.role());
        if (users.existsByEmailIgnoreCase(r.email().trim())) throw ApiException.conflict("A user with this email already exists");
        AppUser u = new AppUser();
        u.setMerchantId(me.merchantId());
        u.setEmail(r.email().trim().toLowerCase());
        u.setFullName(r.fullName().trim());
        u.setPasswordHash(encoder.encode(r.password()));
        u.setRole(r.role());
        u = users.save(u);
        audit.log("USER_CREATED", "USER", u.getId(), "Created " + u.getEmail() + " as " + u.getRole());
        return member(u);
    }

    @PatchMapping("/users/{id}")
    @PreAuthorize(ADMINS)
    @Transactional
    public TeamMember updateUser(@PathVariable UUID id, @RequestBody UpdateUserRequest r) {
        AuthPrincipal me = CurrentUser.get();
        AppUser u = users.findById(id).filter(x -> x.getMerchantId().equals(me.merchantId()))
                .orElseThrow(() -> ApiException.notFound("User not found"));
        if (u.getId().equals(me.userId())) throw ApiException.badRequest("You cannot change your own role or status");
        if (r.role() != null) { guardRole(me, r.role()); u.setRole(r.role()); }
        if (r.active() != null) u.setActive(r.active());
        users.save(u);
        audit.log("USER_UPDATED", "USER", u.getId(), u.getEmail() + " -> role " + u.getRole() + ", active=" + u.isActive());
        return member(u);
    }

    // ---------- API keys ----------
    @GetMapping("/api-keys")
    @PreAuthorize(ADMINS)
    public List<ApiKeyView> keys() {
        return apiKeys.findByMerchantIdOrderByCreatedAtDesc(CurrentUser.get().merchantId()).stream().map(AccountController::view).toList();
    }

    @PostMapping("/api-keys")
    @PreAuthorize(ADMINS)
    @ResponseStatus(HttpStatus.CREATED)
    public ApiKeyCreated createKey(@Valid @RequestBody CreateApiKeyRequest r) {
        AuthPrincipal me = CurrentUser.get();
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        String secret = "pg_test_" + HexFormat.of().formatHex(bytes);
        ApiKey k = new ApiKey();
        k.setMerchantId(me.merchantId());
        k.setName(r.name().trim());
        k.setPrefix(secret.substring(0, 12));
        k.setKeyHash(Hashing.sha256(secret));
        k.setCreatedBy(me.userId());
        k = apiKeys.save(k);
        audit.log("API_KEY_CREATED", "API_KEY", k.getId(), "Key '" + k.getName() + "' (" + k.getPrefix() + "...)");
        return new ApiKeyCreated(view(k), secret);
    }

    @DeleteMapping("/api-keys/{id}")
    @PreAuthorize(ADMINS)
    public ApiKeyView revokeKey(@PathVariable UUID id) {
        AuthPrincipal me = CurrentUser.get();
        ApiKey k = apiKeys.findById(id).filter(x -> x.getMerchantId().equals(me.merchantId()))
                .orElseThrow(() -> ApiException.notFound("API key not found"));
        k.setRevoked(true);
        apiKeys.save(k);
        audit.log("API_KEY_REVOKED", "API_KEY", k.getId(), "Key '" + k.getName() + "' revoked");
        return view(k);
    }

    // ---------- audit trail ----------
    @GetMapping("/audit-logs")
    @PreAuthorize(ADMINS + " or hasRole('SUPPORT')")
    public PageResponse<AuditView> auditLogs(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
                                             @RequestParam(required = false) String action, @RequestParam(required = false) String q) {
        UUID mid = CurrentUser.get().merchantId();
        Specification<AuditLog> spec = (root, cq, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            ps.add(cb.equal(root.get("merchantId"), mid));
            if (action != null && !action.isBlank()) ps.add(cb.equal(root.get("action"), action));
            if (q != null && !q.isBlank()) {
                String like = "%" + q.toLowerCase() + "%";
                ps.add(cb.or(cb.like(cb.lower(root.get("actorEmail")), like), cb.like(cb.lower(root.get("details")), like)));
            }
            return cb.and(ps.toArray(Predicate[]::new));
        };
        var result = auditLogs.findAll(spec, PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by(Sort.Direction.DESC, "createdAt")));
        return PageResponse.of(result, AccountController::auditView);
    }

    // ---------- helpers ----------
    private Merchant merchant(AuthPrincipal p) {
        return merchants.findById(p.merchantId()).orElseThrow(() -> ApiException.notFound("Merchant not found"));
    }

    /** Only a PLATFORM_ADMIN may hand out the PLATFORM_ADMIN role. */
    private static void guardRole(AuthPrincipal me, Role target) {
        if (target == Role.PLATFORM_ADMIN && me.role() != Role.PLATFORM_ADMIN)
            throw ApiException.forbidden("Only a platform admin can assign the PLATFORM_ADMIN role");
    }

    private static TeamMember member(AppUser u) {
        return new TeamMember(u.getId(), u.getEmail(), u.getFullName(), u.getRole(), u.isActive(), u.getCreatedAt(), u.getLastLoginAt());
    }

    private static ApiKeyView view(ApiKey k) {
        return new ApiKeyView(k.getId(), k.getName(), k.getPrefix(), k.isRevoked(), k.getCreatedAt());
    }

    public static AuditView auditView(AuditLog a) {
        return new AuditView(a.getId(), a.getAction(), a.getActorEmail(), a.getActorRole(), a.getEntityType(), a.getEntityId(),
                a.getDetails(), a.getIp(), a.getCorrelationId(), a.getCreatedAt());
    }
}
