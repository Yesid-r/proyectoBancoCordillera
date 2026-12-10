package co.bancocordillera.transferencias.dominio.reglas;

public final class Gmf {
    private static final long PESOS_POR_CADA_MIL = 4;
    private static final long MIL = 1_000;

    private Gmf() {
    }

    public static long calcular(long monto, boolean cuentaExenta) {
        if (cuentaExenta) {
            return 0;
        }
        long milesimas = monto * PESOS_POR_CADA_MIL;
        return redondearAlPesoMasCercano(milesimas);
    }

    private static long redondearAlPesoMasCercano(long milesimas) {
        return (milesimas + MIL / 2) / MIL;
    }
}
