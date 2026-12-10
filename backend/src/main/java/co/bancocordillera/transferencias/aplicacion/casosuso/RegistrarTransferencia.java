package co.bancocordillera.transferencias.aplicacion.casosuso;

import co.bancocordillera.transferencias.aplicacion.modelo.SolicitudTransferencia;
import co.bancocordillera.transferencias.aplicacion.modelo.TransferenciaRegistrada;
import co.bancocordillera.transferencias.aplicacion.puertos.CuentaRepositorio;
import co.bancocordillera.transferencias.aplicacion.puertos.TransferenciaRepositorio;
import co.bancocordillera.transferencias.dominio.modelo.Cuenta;
import co.bancocordillera.transferencias.dominio.modelo.Debito;
import co.bancocordillera.transferencias.dominio.modelo.Transferencia;
import co.bancocordillera.transferencias.excepciones.ConflictoIdempotenciaException;
import co.bancocordillera.transferencias.excepciones.CuentaNoEncontradaException;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Mono;

@Service
public class RegistrarTransferencia {

    private final CuentaRepositorio cuentas;
    private final TransferenciaRepositorio transferencias;
    private final TransactionalOperator transaccion;
    private final Clock reloj;

    public RegistrarTransferencia(CuentaRepositorio cuentas, TransferenciaRepositorio transferencias,
                                  TransactionalOperator transaccion, Clock reloj) {
        this.cuentas = cuentas;
        this.transferencias = transferencias;
        this.transaccion = transaccion;
        this.reloj = reloj;
    }

    public Mono<TransferenciaRegistrada> registrar(String clienteId, long cuentaOrigenId,
                                                   UUID idempotencyKey, SolicitudTransferencia solicitud) {
        String huella = solicitud.huella(cuentaOrigenId);

        return cuentas.bloquearPorId(cuentaOrigenId)
                .filter(cuenta -> cuenta.perteneceA(clienteId))
                .switchIfEmpty(Mono.error(CuentaNoEncontradaException::new))
                .flatMap(cuenta -> transferencias.buscarPorIdempotencia(clienteId, idempotencyKey)
                        .map(previa -> repetir(previa, huella, cuenta))
                        .switchIfEmpty(Mono.defer(() ->
                                registrarNueva(cuenta, clienteId, idempotencyKey, huella, solicitud))))
                .as(transaccion::transactional)
                .onErrorMap(DuplicateKeyException.class, e -> new ConflictoIdempotenciaException());
    }

    private TransferenciaRegistrada repetir(Transferencia previa, String huella, Cuenta cuenta) {
        if (!previa.hashSolicitud().equals(huella)) {
            throw new ConflictoIdempotenciaException();
        }
        return new TransferenciaRegistrada(previa, cuenta.numero(), true);
    }

    private Mono<TransferenciaRegistrada> registrarNueva(Cuenta cuenta, String clienteId, UUID idempotencyKey,
                                                         String huella, SolicitudTransferencia solicitud) {
        Instant ahora = ahoraConLaPrecisionDeLaBase();
        LocalDate hoy = LocalDate.ofInstant(ahora, reloj.getZone());

        Debito debito = cuenta.debitar(solicitud.cuentaDestino(), solicitud.bancoDestino(), solicitud.monto(), hoy);

        Transferencia nueva = new Transferencia(
                UUID.randomUUID(), cuenta.id(), solicitud.cuentaDestino(), solicitud.bancoDestino(),
                debito.monto(), debito.gmf(), debito.totalDebitado(), debito.saldoPosterior(),
                solicitud.descripcion(), ahora, clienteId, idempotencyKey, huella);

        return cuentas.aplicarDebito(cuenta.id(), debito)
                .then(transferencias.guardar(nueva))
                .map(t -> new TransferenciaRegistrada(t, cuenta.numero(), false));
    }

    private Instant ahoraConLaPrecisionDeLaBase() {
        return reloj.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
