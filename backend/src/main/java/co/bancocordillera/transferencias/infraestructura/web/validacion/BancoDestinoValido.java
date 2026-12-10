package co.bancocordillera.transferencias.infraestructura.web.validacion;

import co.bancocordillera.transferencias.dominio.reglas.ReglasTransferencia;

import jakarta.validation.Constraint;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import jakarta.validation.Payload;
import java.lang.annotation.ElementType;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

import java.lang.annotation.Target;

@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = BancoDestinoValido.Validador.class)
public @interface BancoDestinoValido {
    String message() default "El banco destino no es válido.";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validador implements ConstraintValidator<BancoDestinoValido, String> {
        @Override
        public boolean isValid(String valor, ConstraintValidatorContext contexto) {
            return valor == null || valor.isBlank() || ReglasTransferencia.BANCOS_DESTINO.contains(valor);
        }
    }
}
