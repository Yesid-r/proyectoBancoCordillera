package co.bancocordillera.transferencias.infraestructura.web;

/** Encabezado o parámetro inválido; se responde 400 con el campo afectado. */
class SolicitudInvalidaException extends RuntimeException {

    private final String campo;

    SolicitudInvalidaException(String campo, String mensaje) {
        super(mensaje);
        this.campo = campo;
    }

    String getCampo() {
        return campo;
    }
}
