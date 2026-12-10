package co.bancocordillera.transferencias.dominio.reglas;

public final class NumeroCuenta {
    private static final int DIGITOS_VISIBLES = 4;

    private NumeroCuenta() {
    }

    public static String enmascarar(String numero) {
        if (numero == null || numero.length() < DIGITOS_VISIBLES) {
            return "XXXX";
        }
        return "XXXX" + numero.substring(numero.length() - DIGITOS_VISIBLES);
    }
}
