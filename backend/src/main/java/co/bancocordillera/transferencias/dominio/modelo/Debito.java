package co.bancocordillera.transferencias.dominio.modelo;

import java.time.LocalDate;

public record Debito(
        long monto,
        long gmf,
        long totalDebitado,
        long saldoPosterior,
        long acumuladoDia,
        LocalDate fechaAcumulado) {
}
