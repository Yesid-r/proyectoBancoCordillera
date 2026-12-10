package co.bancocordillera.transferencias.infraestructura.web;

import co.bancocordillera.transferencias.aplicacion.PaginaTransferencias;
import co.bancocordillera.transferencias.dominio.Cuenta;
import co.bancocordillera.transferencias.dominio.NumeroCuenta;

import java.util.List;

/**
 * Respuesta del GET. Incluye un resumen de la cuenta (saldo y si está exenta de GMF)
 * para que la pantalla no necesite un endpoint adicional.
 *
 * @param siguienteCursor valor para pedir la página siguiente; null si no hay más.
 */
public record PaginaTransferenciasResponse(
        CuentaResumen cuenta,
        List<TransferenciaResponse> transferencias,
        String siguienteCursor) {

    public record CuentaResumen(long id, String numero, long saldoDisponible, boolean exentaGmf) {
        static CuentaResumen de(Cuenta c) {
            return new CuentaResumen(c.id(), NumeroCuenta.enmascarar(c.numero()), c.saldo(), c.exentaGmf());
        }
    }

    static PaginaTransferenciasResponse de(PaginaTransferencias pagina) {
        Cuenta cuenta = pagina.cuenta();
        return new PaginaTransferenciasResponse(
                CuentaResumen.de(cuenta),
                pagina.transferencias().stream()
                        .map(t -> TransferenciaResponse.deLista(t, cuenta.numero()))
                        .toList(),
                pagina.siguiente() == null ? null : pagina.siguiente().codificar());
    }
}
