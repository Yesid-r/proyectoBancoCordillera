package co.bancocordillera.transferencias.aplicacion.puertos;

import co.bancocordillera.transferencias.dominio.Cuenta;
import co.bancocordillera.transferencias.dominio.Debito;
import reactor.core.publisher.Mono;

public interface CuentaRepositorio {

    Mono<Cuenta> buscarPorId(long id);

    /** Lee la cuenta bloqueando su fila hasta el fin de la transacción (SELECT … FOR UPDATE). */
    Mono<Cuenta> bloquearPorId(long id);

    Mono<Void> aplicarDebito(long cuentaId, Debito debito);
}
