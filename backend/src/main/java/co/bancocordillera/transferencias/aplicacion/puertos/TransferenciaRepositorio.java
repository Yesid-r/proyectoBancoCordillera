package co.bancocordillera.transferencias.aplicacion.puertos;

import co.bancocordillera.transferencias.aplicacion.modelo.Cursor;

import co.bancocordillera.transferencias.dominio.modelo.Transferencia;

import java.util.UUID;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface TransferenciaRepositorio {
    Mono<Transferencia> buscarPorIdempotencia(String clienteId, UUID idempotencyKey);

    Mono<Transferencia> guardar(Transferencia transferencia);

    Flux<Transferencia> buscarPagina(long cuentaOrigenId, Cursor despuesDe, int limite);
}
