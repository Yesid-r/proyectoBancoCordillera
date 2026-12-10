package co.bancocordillera.transferencias.dominio;

/**
 * Gravamen a los movimientos financieros: 4 por cada 1.000 pesos del monto,
 * redondeado al peso más cercano (las mitades suben).
 */
public final class Gmf {

    private static final long POR_MIL = 4;

    private Gmf() {
    }

    public static long calcular(long monto, boolean cuentaExenta) {
        if (cuentaExenta) {
            return 0;
        }
        // Aritmética entera: sumar 500 antes de dividir por 1.000 redondea al peso más cercano.
        return (monto * POR_MIL + 500) / 1000;
    }
}
