package dev.payguard.payments;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "idempotency_records")
@Getter @Setter @NoArgsConstructor
public class IdempotencyRecord {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private UUID merchantId;
    private String idemKey;
    private String requestHash;
    private UUID paymentId;
    private Instant createdAt = Instant.now();
}
