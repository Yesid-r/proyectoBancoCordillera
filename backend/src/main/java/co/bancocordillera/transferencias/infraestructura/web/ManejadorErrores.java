package co.bancocordillera.transferencias.infraestructura.web;

import co.bancocordillera.transferencias.aplicacion.ConflictoIdempotenciaException;
import co.bancocordillera.transferencias.aplicacion.CuentaNoEncontradaException;
import co.bancocordillera.transferencias.dominio.CodigoRegla;
import co.bancocordillera.transferencias.dominio.ReglaNegocioException;
import com.fasterxml.jackson.databind.JsonMappingException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.support.WebExchangeBindException;
import org.springframework.web.server.ServerWebInputException;

import java.net.URI;
import java.util.Comparator;
import java.util.List;

/**
 * Traduce las excepciones a application/problem+json (RFC 9457). Los mensajes son
 * para el cliente: nunca incluyen detalles internos ni datos de la transferencia.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
class ManejadorErrores {

    private static final Logger log = LoggerFactory.getLogger(ManejadorErrores.class);
    private static final String TIPO = "urn:cordillera:problema:";

    record ErrorCampo(String campo, String mensaje) {
    }

    @ExceptionHandler(WebExchangeBindException.class)
    ResponseEntity<ProblemDetail> validacion(WebExchangeBindException e) {
        List<ErrorCampo> errores = e.getFieldErrors().stream()
                .map(f -> new ErrorCampo(f.getField(), f.getDefaultMessage()))
                .sorted(Comparator.comparing(ErrorCampo::campo))
                .toList();
        return datosInvalidos(errores);
    }

    @ExceptionHandler(SolicitudInvalidaException.class)
    ResponseEntity<ProblemDetail> solicitudInvalida(SolicitudInvalidaException e) {
        return datosInvalidos(List.of(new ErrorCampo(e.getCampo(), e.getMessage())));
    }

    @ExceptionHandler(ServerWebInputException.class)
    ResponseEntity<ProblemDetail> entradaIlegible(ServerWebInputException e) {
        String campo = campoConError(e);
        if (campo != null) {
            return datosInvalidos(List.of(new ErrorCampo(campo, "El valor no tiene el formato esperado.")));
        }
        return problema(HttpStatus.BAD_REQUEST, "datos-invalidos", "Datos inválidos",
                "La petición no tiene el formato esperado.");
    }

    @ExceptionHandler(CuentaNoEncontradaException.class)
    ResponseEntity<ProblemDetail> cuentaNoEncontrada(CuentaNoEncontradaException e) {
        return problema(HttpStatus.NOT_FOUND, "cuenta-no-encontrada", "Cuenta no encontrada", e.getMessage());
    }

    @ExceptionHandler(ConflictoIdempotenciaException.class)
    ResponseEntity<ProblemDetail> conflicto(ConflictoIdempotenciaException e) {
        return problema(HttpStatus.CONFLICT, "idempotencia-en-conflicto", "Idempotency-Key en conflicto",
                e.getMessage());
    }

    @ExceptionHandler(ReglaNegocioException.class)
    ResponseEntity<ProblemDetail> reglaNegocio(ReglaNegocioException e) {
        ResponseEntity<ProblemDetail> respuesta = problema(HttpStatus.UNPROCESSABLE_ENTITY,
                e.getCodigo().name().toLowerCase().replace('_', '-'), "Transferencia rechazada", e.getMessage());
        ProblemDetail cuerpo = respuesta.getBody();
        cuerpo.setProperty("codigo", e.getCodigo().name());
        cuerpo.setProperty("errores", List.of(new ErrorCampo(campoDe(e.getCodigo()), e.getMessage())));
        return respuesta;
    }

    @ExceptionHandler({TransientDataAccessException.class, DataAccessResourceFailureException.class})
    ResponseEntity<ProblemDetail> noDisponible(RuntimeException e) {
        log.warn("Base de datos no disponible a tiempo: {}", e.getClass().getSimpleName());
        return problema(HttpStatus.SERVICE_UNAVAILABLE, "servicio-no-disponible", "Servicio no disponible",
                "No pudimos procesar la solicitud a tiempo. Reintenta con la misma Idempotency-Key.");
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> inesperado(Exception e) {
        log.error("Error no controlado", e);
        return problema(HttpStatus.INTERNAL_SERVER_ERROR, "error-interno", "Error interno",
                "Ocurrió un error inesperado.");
    }

    /** Campo del formulario al que se asocia cada regla, para mostrar el error junto a él. */
    private static String campoDe(CodigoRegla codigo) {
        return switch (codigo) {
            case MISMA_CUENTA -> "cuentaDestino";
            case SALDO_INSUFICIENTE, LIMITE_DIARIO_EXCEDIDO -> "monto";
        };
    }

    private static String campoConError(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof JsonMappingException jme && !jme.getPath().isEmpty()) {
                return jme.getPath().get(jme.getPath().size() - 1).getFieldName();
            }
        }
        return null;
    }

    private static ResponseEntity<ProblemDetail> datosInvalidos(List<ErrorCampo> errores) {
        ResponseEntity<ProblemDetail> respuesta = problema(HttpStatus.BAD_REQUEST, "datos-invalidos",
                "Datos inválidos", "Revisa los campos marcados.");
        respuesta.getBody().setProperty("errores", errores);
        return respuesta;
    }

    private static ResponseEntity<ProblemDetail> problema(HttpStatus estado, String tipo, String titulo,
                                                          String detalle) {
        ProblemDetail cuerpo = ProblemDetail.forStatusAndDetail(estado, detalle);
        cuerpo.setType(URI.create(TIPO + tipo));
        cuerpo.setTitle(titulo);
        return ResponseEntity.status(estado).body(cuerpo);
    }
}
