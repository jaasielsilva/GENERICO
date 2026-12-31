package com.example.app.shared.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Limita o tamanho do texto em BYTES (UTF-8), nao em caracteres. Ex.: o BCrypt aceita no maximo 72 bytes, e uma senha
 * de 40 caracteres acentuados ja passa disso. Sem esta validacao a requisicao terminaria em erro 500.
 */
@Documented
@Constraint(validatedBy = MaxUtf8BytesValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface MaxUtf8Bytes {

    int value();

    String message() default "texto longo demais (use menos caracteres acentuados ou especiais)";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
