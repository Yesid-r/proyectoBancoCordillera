package co.bancocordillera.transferencias.infraestructura.web.dto;

import co.bancocordillera.transferencias.dominio.modelo.Transferencia;

import co.bancocordillera.transferencias.dominio.reglas.NumeroCuenta;
import co.bancocordillera.transferencias.dominio.reglas.ReglasTransferencia;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.OffsetDateTime;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record TransferenciaResponse(
        UUID id,
        String cuentaOrigen,
        String cuentaDestino,
        String bancoDestino,
        long monto,
        long gmf,
        long totalDebitado,
        Long saldoDisponible,
        String descripcion,
        OffsetDateTime creadaEn) {
    public static TransferenciaResponse deRegistro(Transferencia t, String numeroOrigen) {
        return de(t, numeroOrigen, t.saldoPosterior());
    }

    public static TransferenciaResponse deLista(Transferencia t, String numeroOrigen) {
        return de(t, numeroOrigen, null);
    }

    private static TransferenciaResponse de(Transferencia t, String numeroOrigen, Long saldoDisponible) {
        return new TransferenciaResponse(
                t.id(),
                NumeroCuenta.enmascarar(numeroOrigen),
                NumeroCuenta.enmascarar(t.cuentaDestino()),
                t.bancoDestino(),
                t.monto(),
                t.gmf(),
                t.totalDebitado(),
                saldoDisponible,
                t.descripcion(),
                t.creadaEn().atZone(ReglasTransferencia.ZONA_BANCO).toOffsetDateTime());
    }
}
