package dev.payguard.payments;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "webhook_events")
@Getter @Setter @NoArgsConstructor
public class WebhookEvent {
    @Id
    private String eventId;
    private String type;
    private Instant receivedAt = Instant.now();
}
