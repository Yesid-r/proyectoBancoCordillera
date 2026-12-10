package co.bancocordillera.transferencias.excepciones;

public class ReglaNegocioException extends RuntimeException {
    private final CodigoRegla codigo;

    public ReglaNegocioException(CodigoRegla codigo, String mensaje) {
        super(mensaje);
        this.codigo = codigo;
    }

    public CodigoRegla getCodigo() {
        return codigo;
    }
}
