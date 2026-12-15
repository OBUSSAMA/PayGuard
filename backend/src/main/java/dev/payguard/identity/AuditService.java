package dev.payguard.identity;

import dev.payguard.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Writes the audit trail. Used for every sensitive action (login, payments, reviews, user changes...). */
@Service
public class AuditService {
    private final AuditLogRepository repo;

    public AuditService(AuditLogRepository repo) { this.repo = repo; }

    /** Logs an action done by the currently authenticated user. */
    public void log(String action, String entityType, Object entityId, String details) {
        var me = CurrentUser.find();
        record(me.map(p -> p.merchantId()).orElse(null), me.map(p -> p.userId()).orElse(null),
               me.map(p -> p.email()).orElse("system"), me.map(p -> p.role().name()).orElse("SYSTEM"),
               action, entityType, entityId, details);
    }

    /** Logs an action when nobody is authenticated yet (login, registration) or by the system. */
    public void record(UUID merchantId, UUID actorId, String email, String role, String action,
                       String entityType, Object entityId, String details) {
        AuditLog a = new AuditLog();
        a.setMerchantId(merchantId);
        a.setActorId(actorId);
        a.setActorEmail(email);
        a.setActorRole(role);
        a.setAction(action);
        a.setEntityType(entityType);
        a.setEntityId(entityId == null ? null : entityId.toString());
        a.setDetails(details != null && details.length() > 500 ? details.substring(0, 500) : details);
        a.setIp(ip());
        a.setCorrelationId(MDC.get("correlationId"));
        repo.save(a);
    }

    private static String ip() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes s) {
            HttpServletRequest r = s.getRequest();
            String xff = r.getHeader("X-Forwarded-For");
            return xff != null && !xff.isBlank() ? xff.split(",")[0].trim() : r.getRemoteAddr();
        }
        return null;
    }
}
