package dev.payguard.notifications;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "notifications")
@Getter @Setter @NoArgsConstructor
public class Notification {
    public enum Severity { INFO, WARNING, CRITICAL }

    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private UUID merchantId;
    private UUID userId;
    private String type;
    private String title;
    private String message;
    @Enumerated(EnumType.STRING)
    private Severity severity = Severity.INFO;
    @Column(name = "is_read")
    private boolean read;
    private String emailStatus;
    private String link;
    private Instant createdAt = Instant.now();
}
