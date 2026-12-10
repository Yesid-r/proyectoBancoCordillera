package co.bancocordillera.transferencias.dominio;

import java.time.LocalDate;

/**
 * Resultado de aplicar una transferencia a la cuenta de origen: lo que se cobra
 * y cómo queda la cuenta.
 */
public record Debito(
        long monto,
        long gmf,
        long totalDebitado,
        long saldoPosterior,
        long acumuladoDia,
        LocalDate fechaAcumulado) {
}
