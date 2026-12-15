package dev.payguard.demo;

import dev.payguard.security.AuthPrincipal;
import dev.payguard.security.CurrentUser;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/demo")
public class DemoController {
    private final DemoDataService data;

    public DemoController(DemoDataService data) { this.data = data; }

    /** Adds synthetic payments to the current (SANDBOX) merchant so an empty account can be explored. */
    @PostMapping("/seed")
    @PreAuthorize("hasAnyRole('MERCHANT_ADMIN','PLATFORM_ADMIN')")
    public Map<String, Integer> seed() {
        AuthPrincipal me = CurrentUser.get();
        return Map.of("created", data.seed(me.merchantId(), me.name(), 40));
    }
}
