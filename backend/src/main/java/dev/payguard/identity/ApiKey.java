package dev.payguard.identity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Merchant integration key. The secret is shown once; only its hash is stored. */
@Entity
@Table(name = "api_keys")
@Getter @Setter @NoArgsConstructor
public class ApiKey {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private UUID merchantId;
    private String name;
    private String prefix;
    private String keyHash;
    private UUID createdBy;
    private boolean revoked;
    private Instant createdAt = Instant.now();
}
