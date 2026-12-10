package co.bancocordillera.transferencias.dominio;

import java.time.Instant;
import java.util.UUID;

/**
 * Transferencia registrada desde una cuenta de origen.
 */
public record Transferencia(
        UUID id,
        long cuentaOrigenId,
        String cuentaDestino,
        String bancoDestino,
        long monto,
        long gmf,
        long totalDebitado,
        long saldoPosterior,
        String descripcion,
        Instant creadaEn,
        String clienteId,
        UUID idempotencyKey,
        String hashSolicitud) {
}
