package co.bancocordillera.transferencias.dominio;

import java.time.LocalDate;

import static co.bancocordillera.transferencias.dominio.ReglasTransferencia.BANCO_PROPIO;
import static co.bancocordillera.transferencias.dominio.ReglasTransferencia.LIMITE_DIARIO;

/**
 * Cuenta de origen. Contiene las reglas que deciden si una transferencia se puede debitar.
 */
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

    /** Lo transferido hoy; el acumulado de un día anterior ya no cuenta. */
    public long transferidoEn(LocalDate hoy) {
        return hoy.equals(fechaAcumulado) ? acumuladoDia : 0;
    }

    /**
     * Valida las reglas de negocio y calcula el débito. No modifica la cuenta:
     * quien llama persiste el resultado dentro de la misma transacción.
     */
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
