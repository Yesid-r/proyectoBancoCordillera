package co.bancocordillera.transferencias.aplicacion;

import co.bancocordillera.transferencias.dominio.Transferencia;

/**
 * Resultado del registro.
 *
 * @param repetida true si la Idempotency-Key ya existía y se devuelve la transferencia original.
 */
public record TransferenciaRegistrada(Transferencia transferencia, String numeroCuentaOrigen, boolean repetida) {
}
