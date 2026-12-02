package de.vantrex.skysens.client.config.annotation;

/**
 * Implemented by the value of a {@code @ConfigEditorButton} option whose description changes at runtime (e.g. a
 * status line). The config screen shows {@link #liveDescription()} instead of the static {@code desc}, re-read every
 * frame, so it must be cheap and must not block.
 */
public interface LiveDescription {

    String liveDescription();
}
