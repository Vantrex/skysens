package de.vantrex.skysens.backend;

import de.vantrex.skysens.shared.SharedInfo;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Minimal endpoint to check that the backend runs and its database answers. */
@RestController
public class StatusController {

    private final JdbcTemplate jdbc;

    public StatusController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/api/status")
    public Map<String, Object> status() {
        Integer db = jdbc.queryForObject("SELECT 1", Integer.class);
        return Map.of(
                "status", "ok",
                "protocolVersion", SharedInfo.PROTOCOL_VERSION,
                "database", db != null && db == 1 ? "ok" : "unavailable");
    }
}
