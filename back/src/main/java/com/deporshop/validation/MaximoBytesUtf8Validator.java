package com.deporshop.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.nio.charset.StandardCharsets;

public class MaximoBytesUtf8Validator implements ConstraintValidator<MaximoBytesUtf8, String> {

    private int maximo;

    @Override
    public void initialize(MaximoBytesUtf8 anotacion) {
        this.maximo = anotacion.value();
    }

    @Override
    public boolean isValid(String valor, ConstraintValidatorContext context) {
        return valor == null || valor.getBytes(StandardCharsets.UTF_8).length <= maximo;
    }
}
