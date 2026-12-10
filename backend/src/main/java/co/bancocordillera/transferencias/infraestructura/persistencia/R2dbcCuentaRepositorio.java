package co.bancocordillera.transferencias.infraestructura.persistencia;

import co.bancocordillera.transferencias.aplicacion.puertos.CuentaRepositorio;

import co.bancocordillera.transferencias.dominio.modelo.Cuenta;
import co.bancocordillera.transferencias.dominio.modelo.Debito;

import io.r2dbc.spi.Readable;

import java.time.LocalDate;
import org.springframework.r2dbc.core.DatabaseClient;

import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;

@Repository
class R2dbcCuentaRepositorio implements CuentaRepositorio {
    private static final String COLUMNAS =
            "SELECT id, numero, cliente_id, saldo, exenta_gmf, acumulado_dia, fecha_acumulado FROM cuenta WHERE id = :id";

    private final DatabaseClient db;

    R2dbcCuentaRepositorio(DatabaseClient db) {
        this.db = db;
    }

    @Override
    public Mono<Cuenta> buscarPorId(long id) {
        return db.sql(COLUMNAS).bind("id", id).map(R2dbcCuentaRepositorio::aCuenta).one();
    }

    @Override
    public Mono<Cuenta> bloquearPorId(long id) {
        return db.sql(COLUMNAS + " FOR UPDATE").bind("id", id).map(R2dbcCuentaRepositorio::aCuenta).one();
    }

    @Override
    public Mono<Void> aplicarDebito(long cuentaId, Debito debito) {
        return db.sql("""
                        UPDATE cuenta
                           SET saldo = :saldo, acumulado_dia = :acumulado, fecha_acumulado = :fecha
                         WHERE id = :id""")
                .bind("saldo", debito.saldoPosterior())
                .bind("acumulado", debito.acumuladoDia())
                .bind("fecha", debito.fechaAcumulado())
                .bind("id", cuentaId)
                .then();
    }

    private static Cuenta aCuenta(Readable fila) {
        return new Cuenta(
                fila.get("id", Long.class),
                fila.get("numero", String.class),
                fila.get("cliente_id", String.class),
                fila.get("saldo", Long.class),
                fila.get("exenta_gmf", Boolean.class),
                fila.get("acumulado_dia", Long.class),
                fila.get("fecha_acumulado", LocalDate.class));
    }
}
