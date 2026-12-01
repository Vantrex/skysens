package de.vantrex.skysens.client.config.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Put on a {@code @ConfigEditorBoolean} option that the user has to confirm before it turns on. Switching it on in
 * the config GUI opens a confirmation screen with this text; only "confirm" sets it. Switching it off needs no
 * confirmation.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface ConfirmEnable {

    String title();

    /** Body text; {@code \n} starts a new line. */
    String message();

    String confirmText() default "Enable";
}
