package co.bancocordillera.transferencias.aplicacion.puertos;

import co.bancocordillera.transferencias.dominio.modelo.Cuenta;

import co.bancocordillera.transferencias.dominio.modelo.Debito;

import reactor.core.publisher.Mono;

public interface CuentaRepositorio {
    Mono<Cuenta> buscarPorId(long id);

    Mono<Cuenta> bloquearPorId(long id);

    Mono<Void> aplicarDebito(long cuentaId, Debito debito);
}
