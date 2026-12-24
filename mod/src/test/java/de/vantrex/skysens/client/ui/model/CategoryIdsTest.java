package de.vantrex.skysens.client.ui.model;

import de.vantrex.skysens.client.config.SkysensConfig;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CategoryIdsTest {

    /** A node with the id the config tree gives the real field (MoulConfig's identifier is the field's toString). */
    private static CategoryNode node(String field) throws NoSuchFieldException {
        String identifier = SkysensConfig.class.getDeclaredField(field).toString();
        return new CategoryNode(CategoryIds.shortId(identifier), field, "");
    }

    private static List<String> ids(List<CategoryNode> nodes) {
        return nodes.stream().map(CategoryNode::id).toList();
    }

    @Test
    void shortIdIsTheFieldName() throws NoSuchFieldException {
        assertEquals("biCategory", node("biCategory").id());
    }

    @Test
    void devCategoryIsHiddenFromPlayers() throws NoSuchFieldException {
        List<CategoryNode> all = List.of(node("generalCategory"), node("devCategory"));
        assertEquals(List.of("generalCategory"), ids(CategoryIds.visible(all, false, false, false)));
        assertEquals(List.of("generalCategory", "devCategory"), ids(CategoryIds.visible(all, true, false, false)));
        assertEquals(List.of("generalCategory", "devCategory"), ids(CategoryIds.visible(all, false, true, false)));
        assertEquals(List.of("generalCategory", "devCategory"), ids(CategoryIds.visible(all, false, false, true)));
    }
}
