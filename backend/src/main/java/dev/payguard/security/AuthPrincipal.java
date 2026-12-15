package dev.payguard.security;

import java.util.UUID;

/** Who is calling: read from the verified JWT on every request. */
public record AuthPrincipal(UUID userId, UUID merchantId, Role role, String email, String name) { }
