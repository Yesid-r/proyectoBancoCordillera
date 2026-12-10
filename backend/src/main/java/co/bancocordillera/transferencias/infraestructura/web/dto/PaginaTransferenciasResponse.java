package co.bancocordillera.transferencias.infraestructura.web.dto;

import co.bancocordillera.transferencias.aplicacion.modelo.PaginaTransferencias;

import co.bancocordillera.transferencias.dominio.modelo.Cuenta;
import co.bancocordillera.transferencias.dominio.reglas.NumeroCuenta;

import java.util.List;

public record PaginaTransferenciasResponse(
        CuentaResumen cuenta,
        List<TransferenciaResponse> transferencias,
        String siguienteCursor) {
    public record CuentaResumen(long id, String numero, long saldoDisponible, boolean exentaGmf) {
        static CuentaResumen de(Cuenta c) {
            return new CuentaResumen(c.id(), NumeroCuenta.enmascarar(c.numero()), c.saldo(), c.exentaGmf());
        }
    }

    public static PaginaTransferenciasResponse de(PaginaTransferencias pagina) {
        Cuenta cuenta = pagina.cuenta();
        return new PaginaTransferenciasResponse(
                CuentaResumen.de(cuenta),
                pagina.transferencias().stream()
                        .map(t -> TransferenciaResponse.deLista(t, cuenta.numero()))
                        .toList(),
                pagina.siguiente() == null ? null : pagina.siguiente().codificar());
    }
}
