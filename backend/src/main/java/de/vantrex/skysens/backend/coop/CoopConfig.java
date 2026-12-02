package de.vantrex.skysens.backend.coop;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Picks the name lookup and the grant check of co-op sharing. */
@Configuration
class CoopConfig {

    @Bean
    NameLookup nameLookup(CoopProperties properties, Clock clock) {
        return switch (properties.nameLookup()) {
            case MOJANG -> new MojangNameLookup(properties, clock);
            case OFFLINE -> new OfflineNameLookup();
        };
    }

    @Bean
    CoopGrantVerifier coopGrantVerifier() {
        return new CoopGrantVerifier.OwnerNamed();
    }
}
