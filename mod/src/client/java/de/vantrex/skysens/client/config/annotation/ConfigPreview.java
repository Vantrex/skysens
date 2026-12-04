package de.vantrex.skysens.client.config.annotation;

import de.vantrex.skysens.client.ui.preview.SectionPreview;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * On a top-level {@code @Accordion} field: while that section is open, the config screen shows a live preview panel
 * next to it. {@link #value()} needs a no-argument constructor; the screen makes one instance per opening. The preview
 * only reads the config. Not persisted, so adding or removing it changes no saved data.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface ConfigPreview {

    Class<? extends SectionPreview> value();
}
