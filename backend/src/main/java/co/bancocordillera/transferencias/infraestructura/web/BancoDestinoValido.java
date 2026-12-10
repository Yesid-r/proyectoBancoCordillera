package co.bancocordillera.transferencias.infraestructura.web;

import co.bancocordillera.transferencias.dominio.ReglasTransferencia;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** El código de banco debe estar en la lista de bancos destino válidos. */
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
            // El vacío lo reporta @NotBlank; aquí solo se valida la pertenencia a la lista.
            return valor == null || valor.isBlank() || ReglasTransferencia.BANCOS_DESTINO.contains(valor);
        }
    }
}
