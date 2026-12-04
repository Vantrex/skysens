package de.vantrex.skysens.backend.common.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The application's time source. */
@Configuration(proxyBeanMethods = false)
public class ClockConfig {

    /** Time source for expiry checks and timestamps; tests replace it to move time without sleeping. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
