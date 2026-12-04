package de.vantrex.skysens.backend.coop.adapter.out;

import de.vantrex.skysens.backend.coop.adapter.out.mojang.MojangNameLookup;
import de.vantrex.skysens.backend.coop.adapter.out.offline.OfflineNameLookup;
import de.vantrex.skysens.backend.coop.application.port.out.NameLookup;
import de.vantrex.skysens.backend.coop.application.service.CoopProperties;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Picks the name lookup adapter of co-op sharing ({@code skysens.coop.name-lookup}). */
@Configuration(proxyBeanMethods = false)
class CoopAdapterConfig {

    @Bean
    NameLookup nameLookup(CoopProperties properties, Clock clock) {
        return switch (properties.nameLookup()) {
            case MOJANG -> new MojangNameLookup(properties, clock);
            case OFFLINE -> new OfflineNameLookup();
        };
    }
}
