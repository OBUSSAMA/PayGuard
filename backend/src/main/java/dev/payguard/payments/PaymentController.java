package dev.payguard.payments;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.payguard.common.ApiException;
import dev.payguard.common.PageResponse;
import dev.payguard.fraud.FraudAssessment;
import dev.payguard.payments.PaymentDtos.*;
import jakarta.validation.Valid;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class PaymentController {
    private static final String WRITERS = "hasAnyRole('MERCHANT_ADMIN','MERCHANT_ANALYST','PLATFORM_ADMIN')";

    private final PaymentService service;
    private final WebhookService webhooks;
    private final ObjectMapper mapper;

    public PaymentController(PaymentService service, WebhookService webhooks, ObjectMapper mapper) {
        this.service = service; this.webhooks = webhooks; this.mapper = mapper;
    }

    @PostMapping("/payments")
    @PreAuthorize(WRITERS)
    public ResponseEntity<PaymentView> create(@Valid @RequestBody CreatePaymentRequest req,
                                              @RequestHeader("Idempotency-Key") String idempotencyKey) {
        CreateResult r = service.create(req, idempotencyKey);
        return ResponseEntity.status(r.replayed() ? HttpStatus.OK : HttpStatus.CREATED)
                .header("Idempotent-Replay", String.valueOf(r.replayed()))
                .body(r.payment());
    }

    @GetMapping("/payments")
    public PageResponse<PaymentView> list(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "15") int size,
                                          @RequestParam(required = false) Payment.Status status,
                                          @RequestParam(required = false) FraudAssessment.Decision decision,
                                          @RequestParam(required = false) String q) {
        return service.search(page, size, status, decision, q);
    }

    @GetMapping("/payments/{id}")
    public PaymentView get(@PathVariable UUID id) { return service.get(id); }

    @PostMapping("/payments/{id}/refund")
    @PreAuthorize("hasAnyRole('MERCHANT_ADMIN','PLATFORM_ADMIN')")
    public PaymentView refund(@PathVariable UUID id) { return service.refund(id); }

    @PostMapping("/payments/{id}/cancel")
    @PreAuthorize(WRITERS)
    public PaymentView cancel(@PathVariable UUID id) { return service.cancel(id); }

    /**
     * SANDBOX helper: acts as the gateway. Builds a signed "payment_intent.succeeded" event and sends it through
     * the real webhook handler (signature check + de-duplication). duplicate=true sends the SAME event twice.
     */
    @PostMapping("/payments/{id}/simulate-webhook")
    @PreAuthorize(WRITERS)
    public SimulationResult simulate(@PathVariable UUID id, @RequestParam(defaultValue = "false") boolean duplicate,
                                     @RequestParam(defaultValue = "succeeded") String outcome) throws Exception {
        Payment p = service.owned(id);
        if (p.getEnvironment() != dev.payguard.identity.Merchant.Environment.SANDBOX) throw ApiException.forbidden("Only available in SANDBOX");
        String type = "failed".equals(outcome) ? "payment_intent.payment_failed" : "payment_intent.succeeded";
        String payload = mapper.writeValueAsString(Map.of("id", "evt_sim_" + UUID.randomUUID(), "type", type,
                "data", Map.of("paymentId", p.getId().toString(), "gatewayRef", String.valueOf(p.getGatewayRef()))));
        String sig = webhooks.sign(payload);
        String first = webhooks.handle(payload, sig);
        String second = duplicate ? webhooks.handle(payload, sig) : null;
        return new SimulationResult(first, second);
    }

    /** Public endpoint called by the gateway. Protected by the signature, not by a login. */
    @PostMapping("/webhooks/stripe")
    public WebhookResult webhook(@RequestBody String payload, @RequestHeader(value = "Stripe-Signature", required = false) String signature) {
        return new WebhookResult(webhooks.handle(payload, signature));
    }
}
