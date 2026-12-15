package dev.payguard.identity;

import dev.payguard.security.Role;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.UUID;

/** Request/response shapes of the identity API. */
public final class IdentityDtos {
    private IdentityDtos() { }

    public static final String PASSWORD_RULE = "^(?=.*[A-Za-z])(?=.*\\d).{8,72}$";
    public static final String PASSWORD_MSG = "Password must be 8+ characters with at least one letter and one number";

    public record RegisterRequest(
            @NotBlank @Size(max = 120) String merchantName,
            @NotBlank @Size(max = 120) String fullName,
            @NotBlank @Email @Size(max = 160) String email,
            @NotBlank @Pattern(regexp = PASSWORD_RULE, message = PASSWORD_MSG) String password) { }

    public record LoginRequest(@NotBlank String email, @NotBlank String password) { }

    public record RefreshRequest(@NotBlank String refreshToken) { }

    public record UserProfile(UUID id, String email, String fullName, Role role, UUID merchantId,
                              String merchantShortId, String merchantName, String environment, Instant lastLoginAt) { }

    public record AuthResponse(String accessToken, String refreshToken, long expiresInSeconds, UserProfile user) { }

    public record MerchantView(UUID id, String shortId, String name, String environment, String webhookUrl,
                               Instant createdAt, long userCount) { }

    public record TeamMember(UUID id, String email, String fullName, Role role, boolean active,
                             Instant createdAt, Instant lastLoginAt) { }

    public record CreateUserRequest(
            @NotBlank @Size(max = 120) String fullName,
            @NotBlank @Email @Size(max = 160) String email,
            @NotBlank @Pattern(regexp = PASSWORD_RULE, message = PASSWORD_MSG) String password,
            @NotNull Role role) { }

    public record UpdateUserRequest(Role role, Boolean active) { }

    public record WebhookRequest(
            @Size(max = 300) @Pattern(regexp = "^$|^https?://.+", message = "Must be an http(s) URL") String webhookUrl) { }

    public record CreateApiKeyRequest(@NotBlank @Size(max = 80) String name) { }

    public record ApiKeyView(UUID id, String name, String prefix, boolean revoked, Instant createdAt) { }

    public record ApiKeyCreated(ApiKeyView key, String secret) { }

    public record AuditView(UUID id, String action, String actorEmail, String actorRole, String entityType,
                            String entityId, String details, String ip, String correlationId, Instant createdAt) { }
}
