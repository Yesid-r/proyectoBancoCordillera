package co.bancocordillera.transferencias.aplicacion;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Datos ya validados en formato con los que el cliente pide una transferencia.
 */
public record SolicitudTransferencia(String cuentaDestino, String bancoDestino, long monto, String descripcion) {

    public SolicitudTransferencia {
        descripcion = (descripcion == null || descripcion.isBlank()) ? null : descripcion.strip();
    }

    /**
     * Huella de la petición para la idempotencia: la misma Idempotency-Key con otra
     * huella es otra intención y se rechaza con 409.
     */
    public String huella(long cuentaOrigenId) {
        String plano = String.join("|",
                Long.toString(cuentaOrigenId),
                cuentaDestino,
                bancoDestino,
                Long.toString(monto),
                descripcion == null ? "" : descripcion);
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(plano.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 no disponible", e);
        }
    }
}
