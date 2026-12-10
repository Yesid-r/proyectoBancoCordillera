package co.bancocordillera.transferencias.excepciones;

public class ConflictoIdempotenciaException extends RuntimeException {
    public ConflictoIdempotenciaException() {
        super("La Idempotency-Key ya se usó con datos diferentes.");
    }
}
