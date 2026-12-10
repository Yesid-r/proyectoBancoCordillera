package co.bancocordillera.transferencias.aplicacion.modelo;

import java.nio.charset.StandardCharsets;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

import java.util.HexFormat;

public record SolicitudTransferencia(String cuentaDestino, String bancoDestino, long monto, String descripcion) {
    public SolicitudTransferencia {
        descripcion = (descripcion == null || descripcion.isBlank()) ? null : descripcion.strip();
    }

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
