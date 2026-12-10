package co.bancocordillera.transferencias.aplicacion;

import co.bancocordillera.transferencias.dominio.Transferencia;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.UUID;

/**
 * Posición en la lista de transferencias (paginación keyset): la fecha y el id de
 * la última transferencia entregada. Viaja como texto opaco; no contiene cuentas,
 * montos ni descripciones.
 */
public record Cursor(Instant creadaEn, UUID id) {

    public static Cursor despuesDe(Transferencia t) {
        return new Cursor(t.creadaEn(), t.id());
    }

    public String codificar() {
        long micros = ChronoUnit.MICROS.between(Instant.EPOCH, creadaEn);
        String plano = micros + ":" + id;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(plano.getBytes(StandardCharsets.UTF_8));
    }

    /** @throws IllegalArgumentException si el texto no es un cursor válido. */
    public static Cursor decodificar(String texto) {
        try {
            String plano = new String(Base64.getUrlDecoder().decode(texto), StandardCharsets.UTF_8);
            String[] partes = plano.split(":", 2);
            Instant creadaEn = Instant.EPOCH.plus(Long.parseLong(partes[0]), ChronoUnit.MICROS);
            return new Cursor(creadaEn, UUID.fromString(partes[1]));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Cursor inválido", e);
        }
    }
}
