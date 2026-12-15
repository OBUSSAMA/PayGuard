package dev.payguard.notifications;

import dev.payguard.identity.AppUser;
import dev.payguard.identity.UserRepository;
import dev.payguard.notifications.Notification.Severity;
import dev.payguard.payments.DomainEvent;
import dev.payguard.security.Role;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/**
 * Turns domain events into in-app notifications for the right roles.
 * The e-mail channel is SIMULATED: it only writes a log line and marks the notification SENT_SIMULATED.
 */
@Service
public class NotificationService {
    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);
    private static final Set<Role> FINANCE = Set.of(Role.MERCHANT_ADMIN, Role.MERCHANT_ANALYST, Role.PLATFORM_ADMIN);
    private static final Set<Role> RISK = Set.of(Role.FRAUD_REVIEWER, Role.MERCHANT_ADMIN, Role.PLATFORM_ADMIN);
    private static final Set<Role> RISK_AND_FINANCE = Set.of(Role.FRAUD_REVIEWER, Role.MERCHANT_ADMIN, Role.MERCHANT_ANALYST, Role.PLATFORM_ADMIN);

    private final NotificationRepository repo;
    private final UserRepository users;

    public NotificationService(NotificationRepository repo, UserRepository users) {
        this.repo = repo; this.users = users;
    }

    @EventListener
    public void on(DomainEvent e) {
        try {
            switch (e.type()) {
                case "PAYMENT_AUTHORIZED" -> send(e, FINANCE, "Payment authorized", Severity.INFO, "#/payments");
                case "PAYMENT_CAPTURED" -> send(e, FINANCE, "Payment captured", Severity.INFO, "#/payments");
                case "PAYMENT_FAILED" -> send(e, FINANCE, "Payment failed", Severity.WARNING, "#/payments");
                case "PAYMENT_REFUNDED" -> send(e, FINANCE, "Payment refunded", Severity.INFO, "#/payments");
                case "FRAUD_REVIEW_REQUIRED" -> send(e, RISK, "Payment needs fraud review", Severity.WARNING, "#/fraud");
                case "FRAUD_BLOCKED" -> send(e, RISK_AND_FINANCE, "Fraud alert: payment blocked", Severity.CRITICAL, "#/payments");
                case "SETTLEMENT_CREATED" -> send(e, FINANCE, "New settlement received", Severity.INFO, "#/reconciliation");
                case "RECONCILIATION_DISCREPANCY" -> send(e, FINANCE, "Reconciliation discrepancy", Severity.WARNING, "#/reconciliation");
                default -> { }
            }
        } catch (Exception ex) {
            log.warn("Could not create notification for {}: {}", e.type(), ex.getMessage()); // never break the payment flow
        }
    }

    private void send(DomainEvent e, Set<Role> roles, String title, Severity severity, String link) {
        for (AppUser u : users.findByMerchantIdAndActiveTrueAndRoleIn(e.merchantId(), roles)) {
            create(u.getMerchantId(), u.getId(), e.type(), title + (e.reference() == null ? "" : " · " + e.reference()), e.message(), severity, link);
            log.info("[EMAIL simulated] to={} subject=\"{}\"", u.getEmail(), title);
        }
    }

    public Notification create(UUID merchantId, UUID userId, String type, String title, String message, Severity severity, String link) {
        Notification n = new Notification();
        n.setMerchantId(merchantId);
        n.setUserId(userId);
        n.setType(type);
        n.setTitle(title.length() > 140 ? title.substring(0, 140) : title);
        n.setMessage(message != null && message.length() > 400 ? message.substring(0, 400) : message);
        n.setSeverity(severity);
        n.setLink(link);
        n.setEmailStatus("SENT_SIMULATED");
        return repo.save(n);
    }
}
