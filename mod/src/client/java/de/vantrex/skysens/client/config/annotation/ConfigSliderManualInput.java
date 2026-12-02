package de.vantrex.skysens.client.config.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface ConfigSliderManualInput {
    double hardMin() default -1.0e300;

    double hardMax() default 1.0e300;
}