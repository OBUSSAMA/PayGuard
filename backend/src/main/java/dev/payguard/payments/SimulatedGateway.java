package dev.payguard.payments;

import java.util.UUID;
import org.springframework.stereotype.Component;

/** Fake processor for demos. Rule: an amount ending in .13 is declined, everything else is authorized. No card data is ever handled. */
@Component
public class SimulatedGateway implements PaymentGateway {

    @Override
    public String authorize(Payment p) {
        if (p.getAmount().remainder(java.math.BigDecimal.ONE).movePointRight(2).intValue() == 13) {
            throw new GatewayDeclinedException("Card declined by issuer (simulated)");
        }
        return "pi_sim_" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
    }

    @Override
    public void refund(Payment p) {
        // nothing to call in the simulation
    }
}
