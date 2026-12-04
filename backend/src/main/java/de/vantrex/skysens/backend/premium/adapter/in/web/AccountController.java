package de.vantrex.skysens.backend.premium.adapter.in.web;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.backend.premium.application.port.in.PremiumQuery;
import de.vantrex.skysens.shared.bi.api.AccountDto;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** {@code GET /api/v1/me}: the logged-in player's account, including whether they are premium. */
@RestController
public class AccountController {

    private final PremiumQuery premium;

    AccountController(PremiumQuery premium) {
        this.premium = premium;
    }

    @GetMapping(ApiPaths.ME)
    public AccountDto me(AuthenticatedPlayer player) {
        return new AccountDto(player.uuid().toString(), player.name(), premium.isPremium(player.uuid()));
    }
}
