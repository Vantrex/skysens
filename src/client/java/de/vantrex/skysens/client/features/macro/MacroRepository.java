package de.vantrex.skysens.client.features.macro;

import com.google.gson.JsonElement;
import com.google.gson.annotations.Expose;
import de.vantrex.skysens.client.features.macro.model.MacroJson;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * Saved to config/skysens/repositories/MacroRepository.json. Don't rename the class or its fields, they are the file
 * name and the JSON keys. Workflows are kept as raw JSON elements (non-objects are skipped when parsing, so one bad entry doesn't reset the file) and parsed by {@link MacroJson}, so nodes of an
 * unknown type survive a save untouched.
 */
@NoArgsConstructor
public class MacroRepository {

    @Expose
    public int version = MacroJson.CURRENT_VERSION;

    @Expose
    public List<JsonElement> workflows = new ArrayList<>();

    /** Set when the file comes from a newer SkySens: then it is never written (not saved, not part of the JSON). */
    public transient boolean readOnly;

}
