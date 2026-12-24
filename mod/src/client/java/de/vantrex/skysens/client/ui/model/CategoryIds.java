package de.vantrex.skysens.client.ui.model;

import java.util.ArrayList;
import java.util.List;

/** Category identifiers and the filter that keeps the Dev category away from players. */
public final class CategoryIds {

    /** Id of the Dev category: the name of its field in {@code SkysensConfig}. */
    public static final String DEV = "devCategory";

    private CategoryIds() {
    }

    /**
     * The field name in a MoulConfig category identifier, which is the field's full {@code toString()}
     * ("public a.Type a.Owner.biCategory" gives "biCategory").
     */
    public static String shortId(String identifier) {
        return identifier.substring(identifier.lastIndexOf('.') + 1);
    }

    /** The categories without Dev, unless asked for, in a development environment or with debug mode on. */
    public static List<CategoryNode> visible(List<CategoryNode> categories, boolean showDev,
                                             boolean developmentEnvironment, boolean debugMode) {
        if (showDev || developmentEnvironment || debugMode) {
            return categories;
        }
        List<CategoryNode> visible = new ArrayList<>(categories);
        visible.removeIf(c -> DEV.equals(c.id()));
        return visible;
    }
}
