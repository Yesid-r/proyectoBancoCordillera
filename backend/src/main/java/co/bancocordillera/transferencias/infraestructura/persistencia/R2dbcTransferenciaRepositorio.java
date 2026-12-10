package co.bancocordillera.transferencias.infraestructura.persistencia;

import co.bancocordillera.transferencias.aplicacion.Cursor;
import co.bancocordillera.transferencias.aplicacion.puertos.TransferenciaRepositorio;
import co.bancocordillera.transferencias.dominio.Transferencia;
import io.r2dbc.spi.Readable;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.UUID;

@Repository
class R2dbcTransferenciaRepositorio implements TransferenciaRepositorio {

    private static final String COLUMNAS = """
            SELECT id, cuenta_origen_id, cuenta_destino, banco_destino, monto, gmf, total_debitado,
                   saldo_posterior, descripcion, creada_en, cliente_id, idempotency_key, hash_solicitud
              FROM transferencia""";

    private final DatabaseClient db;

    R2dbcTransferenciaRepositorio(DatabaseClient db) {
        this.db = db;
    }

    @Override
    public Mono<Transferencia> buscarPorIdempotencia(String clienteId, UUID idempotencyKey) {
        return db.sql(COLUMNAS + " WHERE cliente_id = :cliente AND idempotency_key = :clave")
                .bind("cliente", clienteId)
                .bind("clave", idempotencyKey)
                .map(R2dbcTransferenciaRepositorio::aTransferencia)
                .one();
    }

    @Override
    public Mono<Transferencia> guardar(Transferencia t) {
        DatabaseClient.GenericExecuteSpec insert = db.sql("""
                        INSERT INTO transferencia (id, cuenta_origen_id, cuenta_destino, banco_destino, monto, gmf,
                               total_debitado, saldo_posterior, descripcion, creada_en, cliente_id,
                               idempotency_key, hash_solicitud)
                        VALUES (:id, :origen, :destino, :banco, :monto, :gmf, :total, :saldo, :descripcion,
                                :creadaEn, :cliente, :clave, :hash)""")
                .bind("id", t.id())
                .bind("origen", t.cuentaOrigenId())
                .bind("destino", t.cuentaDestino())
                .bind("banco", t.bancoDestino())
                .bind("monto", t.monto())
                .bind("gmf", t.gmf())
                .bind("total", t.totalDebitado())
                .bind("saldo", t.saldoPosterior())
                .bind("creadaEn", t.creadaEn())
                .bind("cliente", t.clienteId())
                .bind("clave", t.idempotencyKey())
                .bind("hash", t.hashSolicitud());
        insert = t.descripcion() == null
                ? insert.bindNull("descripcion", String.class)
                : insert.bind("descripcion", t.descripcion());
        return insert.then().thenReturn(t);
    }

    @Override
    public Flux<Transferencia> buscarPagina(long cuentaOrigenId, Cursor despuesDe, int limite) {
        // La comparación de filas (creada_en, id) < (:fecha, :id) recorre el índice
        // ix_transferencia_cuenta_fecha desde la posición del cursor, sin OFFSET.
        if (despuesDe == null) {
            return db.sql(COLUMNAS + "\n" + """
                             WHERE cuenta_origen_id = :cuenta
                             ORDER BY creada_en DESC, id DESC
                             LIMIT :limite""")
                    .bind("cuenta", cuentaOrigenId)
                    .bind("limite", limite)
                    .map(R2dbcTransferenciaRepositorio::aTransferencia)
                    .all();
        }
        return db.sql(COLUMNAS + "\n" + """
                         WHERE cuenta_origen_id = :cuenta
                           AND (creada_en, id) < (:fecha, :id)
                         ORDER BY creada_en DESC, id DESC
                         LIMIT :limite""")
                .bind("cuenta", cuentaOrigenId)
                .bind("fecha", despuesDe.creadaEn())
                .bind("id", despuesDe.id())
                .bind("limite", limite)
                .map(R2dbcTransferenciaRepositorio::aTransferencia)
                .all();
    }

    private static Transferencia aTransferencia(Readable fila) {
        return new Transferencia(
                fila.get("id", UUID.class),
                fila.get("cuenta_origen_id", Long.class),
                fila.get("cuenta_destino", String.class),
                fila.get("banco_destino", String.class),
                fila.get("monto", Long.class),
                fila.get("gmf", Long.class),
                fila.get("total_debitado", Long.class),
                fila.get("saldo_posterior", Long.class),
                fila.get("descripcion", String.class),
                fila.get("creada_en", Instant.class),
                fila.get("cliente_id", String.class),
                fila.get("idempotency_key", UUID.class),
                fila.get("hash_solicitud", String.class));
    }
}
