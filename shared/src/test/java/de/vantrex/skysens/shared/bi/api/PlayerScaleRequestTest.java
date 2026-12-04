package de.vantrex.skysens.shared.bi.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Validation and shape of {@code PUT /me/player-scale} bodies, old (uniform) and T058 (per axis). */
class PlayerScaleRequestTest {

    @Test
    void uniformRequestOfOlderBuildsIsTheSameOnEveryAxis() {
        PlayerScaleRequest request = LegacyUniformScale.request(2.5f);
        assertTrue(request.isValid());
        assertEquals(new PlayerShape(2.5f, 2.5f, 2.5f), request.shape());
    }

    @Test
    void uniformScaleIsValidatedAsBefore() {
        for (Float scale : new Float[] {null, 0.05f, 3.01f, -1f, Float.NaN, Float.POSITIVE_INFINITY}) {
            assertFalse(LegacyUniformScale.request(scale).isValid(), "scale " + scale);
        }
        assertTrue(LegacyUniformScale.request(0.1f).isValid());
        assertTrue(LegacyUniformScale.request(3f).isValid());
    }

    @Test
    void axesWinOverTheUniformScale() {
        PlayerScaleRequest request = new PlayerScaleRequest(9f, 2f, 1f, 0.5f);
        assertTrue(request.isValid());
        assertEquals(new PlayerShape(2f, 1f, 0.5f), request.shape());
        // and a request without scale is fine when it has the axes
        assertTrue(new PlayerScaleRequest(null, 2f, 1f, 0.5f).isValid());
    }

    @Test
    void everyAxisIsValidated() {
        assertFalse(new PlayerScaleRequest(1f, 3.01f, 1f, 1f).isValid());
        assertFalse(new PlayerScaleRequest(1f, 1f, 0.05f, 1f).isValid());
        assertFalse(new PlayerScaleRequest(1f, 1f, 1f, Float.NaN).isValid());
        assertTrue(new PlayerScaleRequest(1f, 0.1f, 3f, 0.1f).isValid());
    }

    @Test
    void someAxesMissingIsInvalid() {
        assertFalse(new PlayerScaleRequest(1f, 2f, null, null).isValid());
        assertFalse(new PlayerScaleRequest(1f, null, 2f, 2f).isValid());
        assertThrows(IllegalStateException.class, () -> new PlayerScaleRequest(1f, 2f, null, null).shape());
    }

    @Test
    void requestForAShapeCarriesTheHeightAsUniformScale() {
        PlayerScaleRequest request = PlayerScaleRequest.of(new PlayerShape(2f, 1.5f, 0.5f));
        assertEquals(1.5f, request.scale());
        assertEquals(new PlayerShape(2f, 1.5f, 0.5f), request.shape());
    }

    @Test
    void shapeValidationAndEquality() {
        assertTrue(new PlayerShape(0.1f, 3f, 1f).isValid());
        assertFalse(new PlayerShape(0f, 1f, 1f).isValid());
        assertTrue(new PlayerShape(1f, 2f, 3f).approximatelyEquals(new PlayerShape(1.00001f, 2f, 3f), 1e-4f));
        assertFalse(new PlayerShape(1f, 2f, 3f).approximatelyEquals(new PlayerShape(1f, 2f, 2.9f), 1e-4f));
        assertEquals(2f, LegacyUniformScale.of(new PlayerShape(1f, 2f, 3f)));
    }
}
