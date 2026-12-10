package co.bancocordillera.transferencias.excepciones;

public class CuentaNoEncontradaException extends RuntimeException {
    public CuentaNoEncontradaException() {
        super("La cuenta no existe o no pertenece al cliente.");
    }
}
