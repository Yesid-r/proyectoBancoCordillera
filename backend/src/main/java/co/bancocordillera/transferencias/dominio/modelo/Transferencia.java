package co.bancocordillera.transferencias.dominio.modelo;

import java.time.Instant;

import java.util.UUID;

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
