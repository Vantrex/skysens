package de.vantrex.skysens.backend.status.adapter.in.web;

import de.vantrex.skysens.backend.status.application.port.in.StatusQuery;
import de.vantrex.skysens.shared.SharedInfo;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Minimal endpoint to check that the backend runs, its database answers and whether the Hypixel API is usable. */
@RestController
public class StatusController {

    private final StatusQuery status;

    StatusController(StatusQuery status) {
        this.status = status;
    }

    @GetMapping("/api/status")
    public Map<String, Object> status() {
        return Map.of(
                "status", "ok",
                "protocolVersion", SharedInfo.PROTOCOL_VERSION,
                "database", status.databaseUp() ? "ok" : "unavailable",
                "hypixelApi", status.hypixelApi());
    }
}
