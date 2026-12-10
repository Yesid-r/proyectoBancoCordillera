package co.bancocordillera.transferencias.aplicacion;

/**
 * La cuenta no existe o no es del cliente. Ambos casos se responden igual para no
 * revelar qué cuentas existen.
 */
public class CuentaNoEncontradaException extends RuntimeException {

    public CuentaNoEncontradaException() {
        super("La cuenta no existe o no pertenece al cliente.");
    }
}
