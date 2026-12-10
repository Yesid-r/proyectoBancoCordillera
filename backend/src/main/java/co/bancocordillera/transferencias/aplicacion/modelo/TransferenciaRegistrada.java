package co.bancocordillera.transferencias.aplicacion.modelo;

import co.bancocordillera.transferencias.dominio.modelo.Transferencia;

public record TransferenciaRegistrada(Transferencia transferencia, String numeroCuentaOrigen, boolean repetida) {
}
