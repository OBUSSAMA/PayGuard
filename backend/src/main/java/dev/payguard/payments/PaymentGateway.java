package dev.payguard.payments;

/**
 * The payment processor behind PayGuard. In this project it is simulated (SimulatedGateway).
 * A real Stripe adapter would implement this same interface (Stripe SDK: PaymentIntent create/confirm/refund).
 */
public interface PaymentGateway {
    /** Reserves the money. Returns the gateway reference. Throws GatewayDeclinedException when declined. */
    String authorize(Payment payment);

    void refund(Payment payment);

    class GatewayDeclinedException extends RuntimeException {
        public GatewayDeclinedException(String message) { super(message); }
    }
}
