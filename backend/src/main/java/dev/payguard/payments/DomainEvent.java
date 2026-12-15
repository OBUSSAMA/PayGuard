package dev.payguard.payments;

import java.util.UUID;

/**
 * Published inside the application whenever something important happens (payment authorized, fraud review needed...).
 * Today the notification module listens to it. Publishing the same events to Kafka is the planned next step.
 */
public record DomainEvent(String type, UUID merchantId, UUID paymentId, String reference, String message) { }
