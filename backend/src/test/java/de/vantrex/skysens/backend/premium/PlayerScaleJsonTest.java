package de.vantrex.skysens.backend.premium;

import static org.assertj.core.api.Assertions.assertThat;

import de.vantrex.skysens.shared.bi.api.PlayerScaleRequest;
import de.vantrex.skysens.shared.bi.api.PlayerShape;
import de.vantrex.skysens.shared.bi.api.SharedPlayerScales;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The exact JSON field set of the player-scale API types (T061): no bean-getter leaks such as {@code valid}. */
class PlayerScaleJsonTest {

    // Spring Boot turns FAIL_ON_UNKNOWN_PROPERTIES off, so do the same here.
    private final JsonMapper mapper = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    private static Set<String> fields(JsonNode node) {
        return Set.copyOf(node.propertyNames());
    }

    @Test
    void shapeEntryHasOnlyXYZ() {
        SharedPlayerScales scales = new SharedPlayerScales(Map.of("u", 1f), Map.of("u", new PlayerShape(1f, 2f, 3f)));
        JsonNode json = mapper.valueToTree(scales);
        assertThat(fields(json)).containsExactlyInAnyOrder("scales", "shapes");
        assertThat(fields(json.get("shapes").get("u"))).containsExactlyInAnyOrder("x", "y", "z");
    }

    @Test
    void requestBodyHasOnlyScaleXYZ() {
        JsonNode json = mapper.valueToTree(PlayerScaleRequest.of(new PlayerShape(1f, 2f, 3f)));
        assertThat(fields(json)).containsExactlyInAnyOrder("scale", "x", "y", "z");
    }

    @Test
    void requestStillAcceptsBodiesWithValidField() throws Exception {
        PlayerScaleRequest request = mapper.readValue(
                "{\"scale\":1.0,\"x\":1.0,\"y\":2.0,\"z\":3.0,\"valid\":true}", PlayerScaleRequest.class);
        assertThat(request.inRange()).isTrue();
        assertThat(request.shape()).isEqualTo(new PlayerShape(1f, 2f, 3f));
    }
}
