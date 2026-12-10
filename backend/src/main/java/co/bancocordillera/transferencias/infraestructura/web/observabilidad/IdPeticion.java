package co.bancocordillera.transferencias.infraestructura.web.observabilidad;

import java.util.regex.Pattern;
import org.springframework.web.server.ServerWebExchange;

public final class IdPeticion {

    public static final String ENCABEZADO = "X-Request-Id";
    static final String ATRIBUTO = IdPeticion.class.getName();
    private static final Pattern FORMATO_ACEPTADO = Pattern.compile("[A-Za-z0-9-]{1,64}");

    private IdPeticion() {
    }

    public static String de(ServerWebExchange exchange) {
        String id = exchange.getAttribute(ATRIBUTO);
        return id != null ? id : exchange.getRequest().getId();
    }

    static String resolver(ServerWebExchange exchange) {
        String recibido = exchange.getRequest().getHeaders().getFirst(ENCABEZADO);
        boolean esConfiable = recibido != null && FORMATO_ACEPTADO.matcher(recibido).matches();
        return esConfiable ? recibido : exchange.getRequest().getId();
    }
}
