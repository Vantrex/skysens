package de.vantrex.skysens.backend.premium.adapter.out.persistence;

import de.vantrex.skysens.backend.premium.application.port.out.PremiumRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Repository;

/** The {@code premium_player} table, read only, through JPA. */
@Repository
class PremiumPersistenceAdapter implements PremiumRepository {

    private final PremiumJpaRepository premium;

    PremiumPersistenceAdapter(PremiumJpaRepository premium) {
        this.premium = premium;
    }

    @Override
    public boolean isPremium(UUID player) {
        return premium.existsById(player);
    }

    @Override
    public List<UUID> all() {
        return premium.findAllIds();
    }
}
