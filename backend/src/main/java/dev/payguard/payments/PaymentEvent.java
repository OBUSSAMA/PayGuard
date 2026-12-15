package dev.payguard.payments;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One line of a payment's timeline (created, fraud scored, authorized, captured, refunded...). */
@Entity
@Table(name = "payment_events")
@Getter @Setter @NoArgsConstructor
public class PaymentEvent {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private UUID paymentId;
    private String type;
    private String message;
    private String actorName;
    private Instant createdAt = Instant.now();
}
