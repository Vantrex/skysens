package de.vantrex.skysens.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * The SkySens backend. Code is organised per feature, each one hexagonal ({@code domain}, {@code application},
 * {@code adapter}); see {@code docs/architecture/backend.md}.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class SkysensBackendApplication {

    public static void main(String[] args) {
        SpringApplication.run(SkysensBackendApplication.class, args);
    }
}
