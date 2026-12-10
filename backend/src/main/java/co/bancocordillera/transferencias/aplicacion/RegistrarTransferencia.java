package co.bancocordillera.transferencias.aplicacion;

import co.bancocordillera.transferencias.aplicacion.puertos.CuentaRepositorio;
import co.bancocordillera.transferencias.aplicacion.puertos.TransferenciaRepositorio;
import co.bancocordillera.transferencias.dominio.Cuenta;
import co.bancocordillera.transferencias.dominio.Debito;
import co.bancocordillera.transferencias.dominio.NumeroCuenta;
import co.bancocordillera.transferencias.dominio.Transferencia;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/**
 * Caso de uso: registrar una transferencia a otra cuenta.
 *
 * <p>Todo ocurre en una transacción que empieza bloqueando la fila de la cuenta de
 * origen. Así, dos canales que transfieren desde la misma cuenta al mismo tiempo se
 * atienden uno después del otro y el saldo nunca queda negativo; y un reintento con
 * la misma Idempotency-Key encuentra la transferencia ya registrada.
 */
@Service
public class RegistrarTransferencia {

    private static final Logger log = LoggerFactory.getLogger(RegistrarTransferencia.class);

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
                // Carrera residual: la misma clave usada a la vez desde otra cuenta del cliente.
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
        // PostgreSQL guarda microsegundos; truncar evita que el cursor no coincida con lo guardado.
        Instant ahora = reloj.instant().truncatedTo(ChronoUnit.MICROS);
        LocalDate hoy = LocalDate.ofInstant(ahora, reloj.getZone());

        Debito debito = cuenta.debitar(solicitud.cuentaDestino(), solicitud.bancoDestino(), solicitud.monto(), hoy);

        Transferencia nueva = new Transferencia(
                UUID.randomUUID(), cuenta.id(), solicitud.cuentaDestino(), solicitud.bancoDestino(),
                debito.monto(), debito.gmf(), debito.totalDebitado(), debito.saldoPosterior(),
                solicitud.descripcion(), ahora, clienteId, idempotencyKey, huella);

        return cuentas.aplicarDebito(cuenta.id(), debito)
                .then(transferencias.guardar(nueva))
                .doOnSuccess(t -> log.info("Transferencia registrada id={} cuentaOrigen={} cuentaDestino={} banco={}",
                        t.id(), NumeroCuenta.enmascarar(cuenta.numero()),
                        NumeroCuenta.enmascarar(t.cuentaDestino()), t.bancoDestino()))
                .map(t -> new TransferenciaRegistrada(t, cuenta.numero(), false));
    }
}
