package co.bancocordillera.transferencias.aplicacion;

public class ConflictoIdempotenciaException extends RuntimeException {

    public ConflictoIdempotenciaException() {
        super("La Idempotency-Key ya se usó con datos diferentes.");
    }
}
