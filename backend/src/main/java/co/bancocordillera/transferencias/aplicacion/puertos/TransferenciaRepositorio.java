package co.bancocordillera.transferencias.aplicacion.puertos;

import co.bancocordillera.transferencias.aplicacion.Cursor;
import co.bancocordillera.transferencias.dominio.Transferencia;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.UUID;

public interface TransferenciaRepositorio {

    Mono<Transferencia> buscarPorIdempotencia(String clienteId, UUID idempotencyKey);

    Mono<Transferencia> guardar(Transferencia transferencia);

    /**
     * Transferencias de la cuenta de la más reciente a la más antigua, empezando
     * después del cursor (o desde la más reciente si el cursor es null).
     */
    Flux<Transferencia> buscarPagina(long cuentaOrigenId, Cursor despuesDe, int limite);
}
