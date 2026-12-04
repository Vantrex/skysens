package de.vantrex.skysens.client.config.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.function.BooleanSupplier;

/**
 * Shows the option in the config screen (and its search) only while {@link #value()} answers true. The condition is
 * read when the screen builds its option tree (on opening it), so it must be cheap and must not block. The option's
 * value is kept and still used while it is hidden. {@link #value()} needs a no-argument constructor.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface ConfigShownWhen {

    Class<? extends BooleanSupplier> value();
}
