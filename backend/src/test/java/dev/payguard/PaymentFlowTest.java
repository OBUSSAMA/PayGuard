package dev.payguard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * End-to-end API test on a real PostgreSQL (Testcontainers). Redis points to a port where nothing runs:
 * this also proves the app keeps working when Redis is down (idempotency, rate limiting and the fraud cache degrade gracefully).
 * Skipped automatically when Docker is not available.
 */
@SpringBootTest(properties = {
        "payguard.demo.seed=false",
        "spring.data.redis.url=redis://localhost:6399",
        "spring.data.redis.connect-timeout=100ms",
        "spring.data.redis.timeout=100ms"})
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class PaymentFlowTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", postgres::getJdbcUrl);
        r.add("spring.datasource.username", postgres::getUsername);
        r.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired MockMvc mvc;
    private String token;

    @BeforeEach
    void register() throws Exception {
        String body = "{\"merchantName\":\"Test Shop\",\"fullName\":\"Tess Tester\",\"email\":\"" + UUID.randomUUID() + "@test.dev\",\"password\":\"Test1234\"}";
        String res = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        token = JsonPath.read(res, "$.accessToken");
    }

    private String payment(String key, String amount) throws Exception {
        return mvc.perform(post("/api/payments").header("Authorization", "Bearer " + token).header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":" + amount + ",\"currency\":\"USD\",\"description\":\"test\",\"customerRef\":\"cus_test\"}"))
                .andReturn().getResponse().getContentAsString();
    }

    @Test
    void requiresAuthentication() throws Exception {
        mvc.perform(get("/api/payments")).andExpect(status().isUnauthorized());
    }

    @Test
    void lowRiskPaymentIsAuthorized() throws Exception {
        mvc.perform(post("/api/payments").header("Authorization", "Bearer " + token).header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":25.00,\"currency\":\"USD\",\"description\":\"coffee\",\"customerRef\":\"cus_1\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("AUTHORIZED"))
                .andExpect(jsonPath("$.fraudDecision").value("APPROVE"));
    }

    @Test
    void veryLargePaymentIsBlockedByFraudEngine() throws Exception {
        mvc.perform(post("/api/payments").header("Authorization", "Bearer " + token).header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":9000.00,\"currency\":\"USD\",\"description\":\"big\",\"customerRef\":\"cus_2\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.fraudDecision").value("BLOCK"));
    }

    @Test
    void sameIdempotencyKeyReturnsTheSamePayment() throws Exception {
        String key = UUID.randomUUID().toString();
        String first = payment(key, "40.00");
        String id = JsonPath.read(first, "$.id");

        mvc.perform(post("/api/payments").header("Authorization", "Bearer " + token).header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":40.00,\"currency\":\"USD\",\"description\":\"test\",\"customerRef\":\"cus_test\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replay", "true"))
                .andExpect(jsonPath("$.id").value(id));
    }

    @Test
    void sameKeyWithDifferentBodyIsRejected() throws Exception {
        String key = UUID.randomUUID().toString();
        payment(key, "40.00");
        mvc.perform(post("/api/payments").header("Authorization", "Bearer " + token).header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":99.00,\"currency\":\"USD\",\"description\":\"test\",\"customerRef\":\"cus_test\"}"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void webhookWithBadSignatureIsRejected() throws Exception {
        mvc.perform(post("/api/webhooks/stripe").header("Stripe-Signature", "t=1,v1=bad").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"evt_x\",\"type\":\"payment_intent.succeeded\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void simulatedWebhookCapturesAndDeduplicates() throws Exception {
        String created = payment(UUID.randomUUID().toString(), "60.00");
        String id = JsonPath.read(created, "$.id");
        String res = mvc.perform(post("/api/payments/" + id + "/simulate-webhook?duplicate=true").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertEquals("PROCESSED", JsonPath.read(res, "$.first"));
        assertEquals("DUPLICATE", JsonPath.read(res, "$.second"));
        mvc.perform(get("/api/payments/" + id).header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.status").value("CAPTURED"));
    }
}
