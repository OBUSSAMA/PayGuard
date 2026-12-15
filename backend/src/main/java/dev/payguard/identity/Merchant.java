package dev.payguard.identity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A merchant = a tenant. Every user, payment and record belongs to exactly one merchant. */
@Entity
@Table(name = "merchants")
@Getter @Setter @NoArgsConstructor
public class Merchant {
    public enum Environment { SANDBOX, PRODUCTION }

    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private String name;
    @Enumerated(EnumType.STRING)
    private Environment environment = Environment.SANDBOX;
    private String webhookUrl;
    private Instant createdAt = Instant.now();

    public String shortId() { return "MRC-" + id.toString().substring(0, 8).toUpperCase(); }
}
