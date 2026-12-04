package de.vantrex.skysens.client.features.visuals.render;

import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.features.visuals.config.PlayerScaleAccordion;
import lombok.experimental.UtilityClass;

/**
 * The own scale in the vanilla inventory player preview (T066). Vanilla draws the model with a fixed {@value #BASE_SCALE}
 * pixels per block, centred in the preview box. The own per-axis scale is applied on top, then everything is shrunk by
 * one common factor so the model stays inside the box. The factor never grows the model beyond its real scale.
 */
@UtilityClass
public class InventoryPreviewScale {

    /** Vanilla pixels per block in the preview ({@code extractEntityInInventoryFollowsMouse}'s scale argument). */
    public static final float BASE_SCALE = 30f;

    /** Gap kept to the box edge, in pixels. */
    private static final float MARGIN = 3f;

    /** Half height of the unscaled model in blocks: 0.9 (bounding box half) + 0.0625 (vanilla y offset) + head slack. */
    private static final float HALF_HEIGHT = 1.0f;
    /** Half width of the unscaled model in blocks (arm to arm), and half depth (body). The model turns with the mouse. */
    private static final float HALF_WIDTH = 0.5f;
    private static final float HALF_DEPTH = 0.13f;

    /**
     * @param scale  pixels per block to draw with (replaces {@link #BASE_SCALE})
     * @param shapeX width relative to the height (the model's own frame)
     * @param shapeZ depth relative to the height
     */
    public record Result(float scale, float shapeX, float shapeZ) {
    }

    /** Null when the own scale must not be applied (option or player scaling off, or the scale is 1 on all axes). */
    public static Result compute(int boxWidth, int boxHeight, float baseScale) {
        final PlayerScaleAccordion cfg = SkysensConfig.getInstance().visualsCategory.playerScale;
        if (!cfg.enabled || !cfg.scaleInInventory) {
            return null;
        }
        final float x = cfg.ownX();
        final float y = cfg.ownY();
        final float z = cfg.ownZ();
        if (x == 1f && y == 1f && z == 1f) {
            return null;
        }
        return fit(x, y, z, boxWidth, boxHeight, baseScale);
    }

    /**
     * Pure formula, see {@link #compute}. Also used by the config screen's scale preview (T067).
     */
    public static Result fit(float x, float y, float z, int boxWidth, int boxHeight, float baseScale) {
        // the model's horizontal extent over every rotation is the diagonal of its width/depth rectangle
        final float halfWidthBlocks = (float) Math.hypot(HALF_WIDTH * x, HALF_DEPTH * z);
        final float halfHeightBlocks = HALF_HEIGHT * y;
        final float availableX = boxWidth / 2f - MARGIN;
        final float availableY = boxHeight / 2f - MARGIN;
        float fit = Math.min(availableX / (halfWidthBlocks * baseScale), availableY / (halfHeightBlocks * baseScale));
        fit = Math.min(1f, fit);
        return new Result(baseScale * y * fit, x / y, z / y);
    }

}
