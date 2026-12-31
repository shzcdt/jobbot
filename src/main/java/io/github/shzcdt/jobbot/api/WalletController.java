package io.github.shzcdt.jobbot.api;

import io.github.shzcdt.jobbot.wallet.WalletService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.security.Principal;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
@org.springframework.context.annotation.Profile("!notifications")
class WalletController {

    private final ApiActor actors;
    private final WalletService wallet;

    WalletController(ApiActor actors, WalletService wallet) {
        this.actors = actors;
        this.wallet = wallet;
    }

    @GetMapping("/api/v1/wallet")
    @Operation(summary = "Read your available virtual balance")
    BalanceView balance(Principal principal) {
        return new BalanceView(wallet.availableOf(actors.member(principal)));
    }

    @PostMapping("/api/v1/ops/wallets/{telegramId}/top-ups")
    @Operation(summary = "Credit virtual funds (operator role)")
    TopUpView topUp(@PathVariable @Positive Long telegramId, @RequestHeader("Idempotency-Key") UUID key,
                    @Valid @RequestBody TopUpRequest body) {
        var entry = wallet.topUp(actors.existingMember(telegramId), body.amount(), body.description(), key);
        return new TopUpView(entry.getId());
    }

    record BalanceView(BigDecimal available) {
    }

    record TopUpView(Long entryId) {
    }

    record TopUpRequest(@NotNull @DecimalMin(value = "0", inclusive = false)
                        @Digits(integer = 15, fraction = 4) BigDecimal amount,
                        @Size(max = 255) String description) {
    }
}
