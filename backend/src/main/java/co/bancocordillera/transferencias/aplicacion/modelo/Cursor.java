package co.bancocordillera.transferencias.aplicacion.modelo;

import co.bancocordillera.transferencias.dominio.modelo.Transferencia;

import java.nio.charset.StandardCharsets;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import java.util.Base64;
import java.util.UUID;

public record Cursor(Instant creadaEn, UUID id) {
    public static Cursor despuesDe(Transferencia t) {
        return new Cursor(t.creadaEn(), t.id());
    }

    public String codificar() {
        long micros = ChronoUnit.MICROS.between(Instant.EPOCH, creadaEn);
        String plano = micros + ":" + id;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(plano.getBytes(StandardCharsets.UTF_8));
    }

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
