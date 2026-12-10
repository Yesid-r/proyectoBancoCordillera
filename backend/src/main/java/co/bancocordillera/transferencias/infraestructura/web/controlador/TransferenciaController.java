package co.bancocordillera.transferencias.infraestructura.web.controlador;

import co.bancocordillera.transferencias.aplicacion.casosuso.ConsultarTransferencias;
import co.bancocordillera.transferencias.aplicacion.casosuso.RegistrarTransferencia;
import co.bancocordillera.transferencias.aplicacion.modelo.Cursor;
import co.bancocordillera.transferencias.aplicacion.modelo.TransferenciaRegistrada;
import co.bancocordillera.transferencias.dominio.modelo.Transferencia;
import co.bancocordillera.transferencias.dominio.reglas.NumeroCuenta;
import co.bancocordillera.transferencias.excepciones.SolicitudInvalidaException;
import co.bancocordillera.transferencias.infraestructura.web.dto.PaginaTransferenciasResponse;
import co.bancocordillera.transferencias.infraestructura.web.dto.TransferenciaRequest;
import co.bancocordillera.transferencias.infraestructura.web.dto.TransferenciaResponse;
import co.bancocordillera.transferencias.infraestructura.web.observabilidad.IdPeticion;

import jakarta.validation.Valid;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/v1/cuentas/{cuentaId}/transferencias")
class TransferenciaController {
    private static final Logger log = LoggerFactory.getLogger(TransferenciaController.class);

    static final String CLIENTE = "X-Cliente-Id";
    static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    static final String REPETIDA = "Idempotent-Replayed";

    private static final int TAMANO_POR_DEFECTO = 20;
    private static final int TAMANO_MAXIMO = 50;

    private final RegistrarTransferencia registrar;
    private final ConsultarTransferencias consultar;

    TransferenciaController(RegistrarTransferencia registrar, ConsultarTransferencias consultar) {
        this.registrar = registrar;
        this.consultar = consultar;
    }

    @PostMapping
    Mono<ResponseEntity<TransferenciaResponse>> registrar(
            @PathVariable long cuentaId,
            @RequestHeader(value = CLIENTE, required = false) String clienteId,
            @RequestHeader(value = IDEMPOTENCY_KEY, required = false) String idempotencyKey,
            @Valid @RequestBody TransferenciaRequest cuerpo,
            ServerWebExchange exchange) {
        String cliente = exigirCliente(clienteId);
        UUID clave = exigirUuid(idempotencyKey);

        return registrar.registrar(cliente, cuentaId, clave, cuerpo.aSolicitud())
                .doOnNext(r -> registrarEvento(r, cuentaId, IdPeticion.de(exchange)))
                .map(r -> ResponseEntity.status(HttpStatus.CREATED)
                        .header(REPETIDA, Boolean.toString(r.repetida()))
                        .body(TransferenciaResponse.deRegistro(r.transferencia(), r.numeroCuentaOrigen())));
    }

    @GetMapping
    Mono<PaginaTransferenciasResponse> consultar(
            @PathVariable long cuentaId,
            @RequestHeader(value = CLIENTE, required = false) String clienteId,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) String tamano) {
        String cliente = exigirCliente(clienteId);
        int tamanoPagina = leerTamano(tamano);
        Cursor despuesDe = leerCursor(cursor);

        return consultar.consultar(cliente, cuentaId, despuesDe, tamanoPagina)
                .map(PaginaTransferenciasResponse::de);
    }

    private static void registrarEvento(TransferenciaRegistrada registro, long cuentaId, String idPeticion) {
        Transferencia t = registro.transferencia();
        if (registro.repetida()) {
            log.info("transferencia_repetida reqId={} id={} cuentaId={}", idPeticion, t.id(), cuentaId);
            return;
        }
        log.info("transferencia_registrada reqId={} id={} cuentaId={} cuentaOrigen={} cuentaDestino={} banco={}",
                idPeticion, t.id(), cuentaId, NumeroCuenta.enmascarar(registro.numeroCuentaOrigen()),
                NumeroCuenta.enmascarar(t.cuentaDestino()), t.bancoDestino());
    }

    private static String exigirCliente(String clienteId) {
        if (clienteId == null || clienteId.isBlank()) {
            throw new SolicitudInvalidaException(CLIENTE, "Falta el encabezado X-Cliente-Id.");
        }
        return clienteId;
    }

    private static UUID exigirUuid(String valor) {
        if (valor == null || valor.isBlank()) {
            throw new SolicitudInvalidaException(IDEMPOTENCY_KEY, "Falta el encabezado Idempotency-Key.");
        }
        try {
            return UUID.fromString(valor);
        } catch (IllegalArgumentException e) {
            throw new SolicitudInvalidaException(IDEMPOTENCY_KEY, "Idempotency-Key debe ser un UUID.");
        }
    }

    private static int leerTamano(String tamano) {
        if (tamano == null) {
            return TAMANO_POR_DEFECTO;
        }
        int valor = tamano.matches("\\d{1,2}") ? Integer.parseInt(tamano) : 0;
        if (valor < 1 || valor > TAMANO_MAXIMO) {
            throw new SolicitudInvalidaException("tamano", "tamano debe ser un entero entre 1 y 50.");
        }
        return valor;
    }

    private static Cursor leerCursor(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return null;
        }
        try {
            return Cursor.decodificar(cursor);
        } catch (IllegalArgumentException e) {
            throw new SolicitudInvalidaException("cursor", "El cursor no es válido.");
        }
    }
}
