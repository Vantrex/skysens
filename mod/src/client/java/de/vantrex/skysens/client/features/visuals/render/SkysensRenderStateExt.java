package de.vantrex.skysens.client.features.visuals.render;

/**
 * Duck interface mixed into {@code EntityRenderState} to carry Skysens scale values from extraction to submit.
 */
public interface SkysensRenderStateExt {

    float skysens$getModelScale();

    void skysens$setModelScale(float scale);

    /** Width factor of a living model on top of the uniform scale, in the model's frame (T058). */
    float skysens$getShapeX();

    /** Depth factor of a living model on top of the uniform scale, in the model's frame (T058). */
    float skysens$getShapeZ();

    void skysens$setShape(float x, float z);

    float skysens$getNameTagScale();

    void skysens$setNameTagScale(float scale);

}
