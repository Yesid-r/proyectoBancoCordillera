package co.bancocordillera.transferencias.dominio.modelo;

import co.bancocordillera.transferencias.dominio.reglas.Gmf;

import co.bancocordillera.transferencias.excepciones.CodigoRegla;
import co.bancocordillera.transferencias.excepciones.ReglaNegocioException;

import java.time.LocalDate;

import static co.bancocordillera.transferencias.dominio.reglas.ReglasTransferencia.BANCO_PROPIO;

import static co.bancocordillera.transferencias.dominio.reglas.ReglasTransferencia.LIMITE_DIARIO;

public record Cuenta(
        long id,
        String numero,
        String clienteId,
        long saldo,
        boolean exentaGmf,
        long acumuladoDia,
        LocalDate fechaAcumulado) {
    public boolean perteneceA(String cliente) {
        return clienteId.equals(cliente);
    }

    public long transferidoEn(LocalDate hoy) {
        return hoy.equals(fechaAcumulado) ? acumuladoDia : 0;
    }

    public Debito debitar(String cuentaDestino, String bancoDestino, long monto, LocalDate hoy) {
        if (BANCO_PROPIO.equals(bancoDestino) && numero.equals(cuentaDestino)) {
            throw new ReglaNegocioException(CodigoRegla.MISMA_CUENTA,
                    "La cuenta destino no puede ser la misma cuenta de origen.");
        }

        long acumuladoConEsta = transferidoEn(hoy) + monto;
        if (acumuladoConEsta > LIMITE_DIARIO) {
            throw new ReglaNegocioException(CodigoRegla.LIMITE_DIARIO_EXCEDIDO,
                    "La transferencia supera el límite diario de 5.000.000 de esta cuenta.");
        }

        long gmf = Gmf.calcular(monto, exentaGmf);
        long total = monto + gmf;
        if (total > saldo) {
            throw new ReglaNegocioException(CodigoRegla.SALDO_INSUFICIENTE,
                    "El saldo disponible no cubre el monto más el GMF.");
        }

        return new Debito(monto, gmf, total, saldo - total, acumuladoConEsta, hoy);
    }
}
