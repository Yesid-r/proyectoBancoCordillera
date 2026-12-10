package co.bancocordillera.transferencias.aplicacion;

import co.bancocordillera.transferencias.dominio.Cuenta;
import co.bancocordillera.transferencias.dominio.Transferencia;

import java.util.List;

/**
 * @param siguiente cursor para pedir la página siguiente, o null si no hay más.
 */
public record PaginaTransferencias(Cuenta cuenta, List<Transferencia> transferencias, Cursor siguiente) {
}
