package co.bancocordillera.transferencias.infraestructura.web.observabilidad;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;
import reactor.core.publisher.SignalType;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class RegistroDePeticiones implements WebFilter {

    private static final Logger log = LoggerFactory.getLogger(RegistroDePeticiones.class);
    private static final long NANOS_POR_MILISEGUNDO = 1_000_000;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain cadena) {
        String id = IdPeticion.resolver(exchange);
        exchange.getAttributes().put(IdPeticion.ATRIBUTO, id);
        exchange.getResponse().getHeaders().set(IdPeticion.ENCABEZADO, id);
        long inicio = System.nanoTime();

        return cadena.filter(exchange)
                .doFinally(senal -> log.info("peticion reqId={} metodo={} ruta={} estado={} duracion_ms={}",
                        id,
                        exchange.getRequest().getMethod(),
                        exchange.getRequest().getPath().value(),
                        estado(exchange, senal),
                        (System.nanoTime() - inicio) / NANOS_POR_MILISEGUNDO));
    }

    private static String estado(ServerWebExchange exchange, SignalType senal) {
        if (senal == SignalType.CANCEL) {
            return "cancelada_por_el_cliente";
        }
        HttpStatusCode estado = exchange.getResponse().getStatusCode();
        return estado == null ? "desconocido" : Integer.toString(estado.value());
    }
}
