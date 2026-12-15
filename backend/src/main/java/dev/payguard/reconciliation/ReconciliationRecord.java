package dev.payguard.reconciliation;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One captured payment compared with what the processor reported. */
@Entity
@Table(name = "reconciliation_records")
@Getter @Setter @NoArgsConstructor
public class ReconciliationRecord {
    public enum Status { MATCHED, UNMATCHED, DISCREPANCY }

    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private UUID merchantId;
    private UUID settlementId;
    private UUID paymentId;
    @Enumerated(EnumType.STRING)
    private Status status;
    private BigDecimal expectedAmount;
    private BigDecimal actualAmount;
    private BigDecimal difference;
    private String note;
    private Instant createdAt = Instant.now();
}
