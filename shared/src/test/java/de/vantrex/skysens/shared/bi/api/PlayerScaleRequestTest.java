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
        assertTrue(request.inRange());
        assertEquals(new PlayerShape(2.5f, 2.5f, 2.5f), request.shape());
    }

    @Test
    void uniformScaleIsValidatedAsBefore() {
        for (Float scale : new Float[] {null, 0.05f, 3.01f, -1f, Float.NaN, Float.POSITIVE_INFINITY}) {
            assertFalse(LegacyUniformScale.request(scale).inRange(), "scale " + scale);
        }
        assertTrue(LegacyUniformScale.request(0.1f).inRange());
        assertTrue(LegacyUniformScale.request(3f).inRange());
    }

    @Test
    void axesWinOverTheUniformScale() {
        PlayerScaleRequest request = new PlayerScaleRequest(9f, 2f, 1f, 0.5f);
        assertTrue(request.inRange());
        assertEquals(new PlayerShape(2f, 1f, 0.5f), request.shape());
        // and a request without scale is fine when it has the axes
        assertTrue(new PlayerScaleRequest(null, 2f, 1f, 0.5f).inRange());
    }

    @Test
    void everyAxisIsValidated() {
        assertFalse(new PlayerScaleRequest(1f, 3.01f, 1f, 1f).inRange());
        assertFalse(new PlayerScaleRequest(1f, 1f, 0.05f, 1f).inRange());
        assertFalse(new PlayerScaleRequest(1f, 1f, 1f, Float.NaN).inRange());
        assertTrue(new PlayerScaleRequest(1f, 0.1f, 3f, 0.1f).inRange());
    }

    @Test
    void someAxesMissingIsInvalid() {
        assertFalse(new PlayerScaleRequest(1f, 2f, null, null).inRange());
        assertFalse(new PlayerScaleRequest(1f, null, 2f, 2f).inRange());
        assertThrows(IllegalStateException.class, () -> new PlayerScaleRequest(1f, 2f, null, null).shape());
    }

    @Test
    void requestForAShapeCarriesTheGeometricMeanAsUniformScale() {
        PlayerScaleRequest request = PlayerScaleRequest.of(new PlayerShape(2f, 1.5f, 0.5f));
        assertEquals((float) Math.cbrt(1.5), request.scale(), 1e-6f);
        assertEquals(new PlayerShape(2f, 1.5f, 0.5f), request.shape());
    }

    @Test
    void shapeValidationAndEquality() {
        assertTrue(new PlayerShape(0.1f, 3f, 1f).inRange());
        assertFalse(new PlayerShape(0f, 1f, 1f).inRange());
        assertTrue(new PlayerShape(1f, 2f, 3f).approximatelyEquals(new PlayerShape(1.00001f, 2f, 3f), 1e-4f));
        assertFalse(new PlayerShape(1f, 2f, 3f).approximatelyEquals(new PlayerShape(1f, 2f, 2.9f), 1e-4f));
        assertEquals((float) Math.cbrt(6), LegacyUniformScale.of(new PlayerShape(1f, 2f, 3f)), 1e-6f);
        // a uniform shape keeps its value; the mean stays within the allowed range
        assertEquals(0.4f, LegacyUniformScale.of(LegacyUniformScale.shape(0.4f)), 1e-6f);
        assertEquals(1f, LegacyUniformScale.of(new PlayerShape(2f, 1f, 0.5f)));
        assertEquals(3f, LegacyUniformScale.of(new PlayerShape(3f, 3f, 3f)));
        assertEquals(0.1f, LegacyUniformScale.of(new PlayerShape(0.1f, 0.1f, 0.1f)));
    }
}
