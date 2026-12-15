package dev.payguard.demo;

import dev.payguard.identity.AppUser;
import dev.payguard.identity.Merchant;
import dev.payguard.identity.MerchantRepository;
import dev.payguard.identity.UserRepository;
import dev.payguard.notifications.Notification;
import dev.payguard.notifications.NotificationService;
import dev.payguard.security.Role;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** On the first start (empty database) creates the demo merchant "Acme Commerce", one user per role and demo payments. */
@Component
public class DemoSeeder implements CommandLineRunner {
    private static final Logger log = LoggerFactory.getLogger(DemoSeeder.class);
    public static final String DEMO_PASSWORD = "Demo@1234";

    private final boolean enabled;
    private final MerchantRepository merchants;
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final DemoDataService data;
    private final NotificationService notifications;

    public DemoSeeder(@Value("${payguard.demo.seed}") boolean enabled, MerchantRepository merchants, UserRepository users,
                      PasswordEncoder encoder, DemoDataService data, NotificationService notifications) {
        this.enabled = enabled; this.merchants = merchants; this.users = users;
        this.encoder = encoder; this.data = data; this.notifications = notifications;
    }

    @Override
    public void run(String... args) {
        if (!enabled || merchants.count() > 0) return;
        Merchant m = new Merchant();
        m.setName("Acme Commerce");
        m = merchants.save(m);
        AppUser admin = user(m, "Sofia Merchant-Admin", "admin@payguard.demo", Role.MERCHANT_ADMIN);
        AppUser analyst = user(m, "Adam Analyst", "analyst@payguard.demo", Role.MERCHANT_ANALYST);
        AppUser reviewer = user(m, "Rania Fraud-Reviewer", "reviewer@payguard.demo", Role.FRAUD_REVIEWER);
        user(m, "Sam Support", "support@payguard.demo", Role.SUPPORT);
        user(m, "Paula Platform-Admin", "platform@payguard.demo", Role.PLATFORM_ADMIN);

        data.seed(m.getId(), admin.getFullName(), 70);

        notifications.create(m.getId(), reviewer.getId(), "FRAUD_REVIEW_REQUIRED", "Payments waiting in the review queue", "Open the fraud review queue to approve or block them.", Notification.Severity.WARNING, "#/fraud");
        notifications.create(m.getId(), admin.getId(), "RECONCILIATION_DISCREPANCY", "Reconciliation discrepancies found", "Some captured payments were settled for a different amount.", Notification.Severity.WARNING, "#/reconciliation");
        notifications.create(m.getId(), admin.getId(), "WELCOME", "Welcome to PayGuard", "This is a SANDBOX merchant filled with synthetic demo data.", Notification.Severity.INFO, "#/dashboard");
        notifications.create(m.getId(), analyst.getId(), "WELCOME", "Welcome to PayGuard", "Try creating a payment and watch the fraud score decide its fate.", Notification.Severity.INFO, "#/payments");
        log.info("Demo data created. Sign in with admin@payguard.demo / {}", DEMO_PASSWORD);
    }

    private AppUser user(Merchant m, String name, String email, Role role) {
        AppUser u = new AppUser();
        u.setMerchantId(m.getId());
        u.setFullName(name);
        u.setEmail(email);
        u.setPasswordHash(encoder.encode(DEMO_PASSWORD));
        u.setRole(role);
        return users.save(u);
    }
}
