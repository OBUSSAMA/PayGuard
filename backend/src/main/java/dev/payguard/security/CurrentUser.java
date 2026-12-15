package dev.payguard.security;

import dev.payguard.common.ApiException;
import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

public final class CurrentUser {
    private CurrentUser() { }

    public static Optional<AuthPrincipal> find() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a != null && a.getPrincipal() instanceof AuthPrincipal p) return Optional.of(p);
        return Optional.empty();
    }

    public static AuthPrincipal get() {
        return find().orElseThrow(() -> ApiException.unauthorized("Not authenticated"));
    }
}
