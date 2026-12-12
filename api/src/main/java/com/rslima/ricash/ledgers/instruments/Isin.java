package com.rslima.ricash.ledgers.instruments;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.PARAMETER;
import static java.lang.annotation.ElementType.RECORD_COMPONENT;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

/**
 * An ISIN (ISO 6166): a two-letter country code, nine letters or digits and a
 * check digit that matches the other eleven, e.g. {@code US0378331005}. Any
 * letter case and surrounding whitespace pass, since the instrument service
 * normalizes the value. Null and blank are valid (the ISIN is optional).
 *
 * <p>Every ISIN the daily price refresh sees costs EODHD calls, so text that
 * cannot be an ISIN is refused before anything is stored.
 */
@Constraint(validatedBy = IsinValidator.class)
@Target({FIELD, PARAMETER, RECORD_COMPONENT})
@Retention(RUNTIME)
@Documented
public @interface Isin {

    String message() default "must be an ISIN: 2-letter country code, 9 letters or digits and a check digit, "
            + "e.g. US0378331005";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
