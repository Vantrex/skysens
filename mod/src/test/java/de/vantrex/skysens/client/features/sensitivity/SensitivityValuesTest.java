package de.vantrex.skysens.client.features.sensitivity;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class SensitivityValuesTest {

    @Test
    void everySliderStepSurvivesSavingAndShowingAgain() {
        for (int slider = 1; slider <= 100; slider++) {
            assertEquals(slider, SensitivityValues.savedToSlider(SensitivityValues.sliderToSaved(slider)));
        }
    }

    @Test
    void noCustomValueAppliesWithoutASwitchOrASavedValue() {
        assertNull(SensitivityValues.applied(true, null));
        assertNull(SensitivityValues.applied(false, 0.5F));
        assertEquals(0.5F, SensitivityValues.applied(true, 0.5F));
    }

    @Test
    void onlyValuesAboveOneAreRepairedAndOnlyOnce() {
        assertNull(SensitivityValues.repair(null));
        assertEquals(0F, SensitivityValues.repair(0F));
        assertEquals(0.5F, SensitivityValues.repair(0.5F));
        assertEquals(1F, SensitivityValues.repair(1F));
        assertEquals(0.5F, SensitivityValues.repair(50F));
        assertEquals(1F, SensitivityValues.repair(100F));
        assertEquals(0.5F, SensitivityValues.repair(SensitivityValues.repair(50F)));
    }

    @Test
    void loadedZoneValuesAreRepairedAndLocationValuesKept() {
        final SensitivityConfiguration config = new Gson().fromJson("""
                {"locationSensitivities": {"HUB": {"enabled": true, "sensitivity": 0.3, "zoneSensitivities": {
                  "VILLAGE": {"enabled": true, "sensitivity": 60.0},
                  "BANK": {"enabled": false, "sensitivity": 0.7},
                  "UNSET": {"enabled": true}
                }}}}""", SensitivityConfiguration.class);

        SensitivityValues.repairZones(config);

        final var location = config.getLocationSensitivities().values().iterator().next();
        assertEquals(0.3F, location.getSensitivity());
        assertEquals(0.6F, location.getZoneSensitivities().get("VILLAGE").getSensitivity());
        assertEquals(0.7F, location.getZoneSensitivities().get("BANK").getSensitivity());
        assertNull(location.getZoneSensitivities().get("UNSET").getSensitivity());
    }

    @Test
    void anEmptyConfigFileIsLeftAlone() {
        assertDoesNotThrow(() -> SensitivityValues.repairZones(null));
    }
}
