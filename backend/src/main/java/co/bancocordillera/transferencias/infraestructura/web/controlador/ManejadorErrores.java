package co.bancocordillera.transferencias.infraestructura.web.controlador;

import co.bancocordillera.transferencias.excepciones.CodigoRegla;
import co.bancocordillera.transferencias.excepciones.ConflictoIdempotenciaException;
import co.bancocordillera.transferencias.excepciones.CuentaNoEncontradaException;
import co.bancocordillera.transferencias.excepciones.ReglaNegocioException;
import co.bancocordillera.transferencias.excepciones.SolicitudInvalidaException;
import co.bancocordillera.transferencias.infraestructura.web.observabilidad.IdPeticion;

import com.fasterxml.jackson.databind.JsonMappingException;
import io.r2dbc.spi.R2dbcException;
import io.r2dbc.spi.R2dbcTimeoutException;
import java.net.URI;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeoutException;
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
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.ServerWebInputException;

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
class ManejadorErrores {
    private static final Logger log = LoggerFactory.getLogger(ManejadorErrores.class);
    private static final String TIPO = "urn:cordillera:problema:";
    private static final String SQLSTATE_TIMEOUT_DE_SENTENCIA = "57014";
    private static final String SQLSTATE_TIMEOUT_DE_BLOQUEO = "55P03";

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
    ResponseEntity<ProblemDetail> conflicto(ConflictoIdempotenciaException e, ServerWebExchange exchange) {
        log.warn("idempotencia_en_conflicto reqId={}", IdPeticion.de(exchange));
        return problema(HttpStatus.CONFLICT, "idempotencia-en-conflicto", "Idempotency-Key en conflicto",
                e.getMessage());
    }

    @ExceptionHandler(ReglaNegocioException.class)
    ResponseEntity<ProblemDetail> reglaNegocio(ReglaNegocioException e, ServerWebExchange exchange) {
        log.info("transferencia_rechazada reqId={} codigo={}", IdPeticion.de(exchange), e.getCodigo());
        ResponseEntity<ProblemDetail> respuesta = problema(HttpStatus.UNPROCESSABLE_ENTITY,
                e.getCodigo().name().toLowerCase().replace('_', '-'), "Transferencia rechazada", e.getMessage());
        ProblemDetail cuerpo = respuesta.getBody();
        cuerpo.setProperty("codigo", e.getCodigo().name());
        cuerpo.setProperty("errores", List.of(new ErrorCampo(campoDelFormularioPara(e.getCodigo()), e.getMessage())));
        return respuesta;
    }

    @ExceptionHandler({TransientDataAccessException.class, DataAccessResourceFailureException.class})
    ResponseEntity<ProblemDetail> noDisponible(RuntimeException e, ServerWebExchange exchange) {
        log.warn("servicio_no_disponible reqId={} causa={}", IdPeticion.de(exchange), causaDeIndisponibilidad(e));
        return problema(HttpStatus.SERVICE_UNAVAILABLE, "servicio-no-disponible", "Servicio no disponible",
                "No pudimos procesar la solicitud a tiempo. Reintenta con la misma Idempotency-Key.");
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> inesperado(Exception e, ServerWebExchange exchange) {
        log.error("error_no_controlado reqId={}", IdPeticion.de(exchange), e);
        return problema(HttpStatus.INTERNAL_SERVER_ERROR, "error-interno", "Error interno",
                "Ocurrió un error inesperado.");
    }

    private static String campoDelFormularioPara(CodigoRegla codigo) {
        return switch (codigo) {
            case MISMA_CUENTA -> "cuentaDestino";
            case SALDO_INSUFICIENTE, LIMITE_DIARIO_EXCEDIDO -> "monto";
        };
    }

    private static String causaDeIndisponibilidad(Throwable e) {
        Throwable raiz = e;
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof R2dbcException r && SQLSTATE_TIMEOUT_DE_SENTENCIA.equals(r.getSqlState())) {
                return "timeout_de_sentencia";
            }
            if (t instanceof R2dbcException r && SQLSTATE_TIMEOUT_DE_BLOQUEO.equals(r.getSqlState())) {
                return "timeout_de_bloqueo";
            }
            if (t instanceof R2dbcTimeoutException || t instanceof TimeoutException) {
                return "espera_de_conexion_agotada";
            }
            raiz = t;
        }
        return raiz.getClass().getSimpleName();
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
