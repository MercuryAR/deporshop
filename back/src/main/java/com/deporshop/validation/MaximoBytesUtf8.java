package com.deporshop.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * El texto, codificado en UTF-8, no supera {@link #value()} bytes. Se usa para la contraseña:
 * BCrypt solo admite hasta 72 bytes y con letras acentuadas o emojis cada carácter ocupa más de uno.
 * Un valor null se considera válido (lo controla {@code @NotBlank}).
 */
@Documented
@Constraint(validatedBy = MaximoBytesUtf8Validator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface MaximoBytesUtf8 {

    int value();

    String message();

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
