package co.bancocordillera.transferencias.aplicacion;

import co.bancocordillera.transferencias.aplicacion.puertos.CuentaRepositorio;
import co.bancocordillera.transferencias.aplicacion.puertos.TransferenciaRepositorio;
import co.bancocordillera.transferencias.dominio.Transferencia;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.util.List;

/**
 * Caso de uso: consultar las transferencias de una cuenta, por páginas.
 *
 * <p>Paginación keyset: cada página continúa después de la última transferencia
 * entregada, usando el índice (cuenta_origen_id, creada_en DESC, id DESC). No se
 * cuenta el total ni se usa OFFSET, que en cuentas con millones de transferencias
 * fueron la causa del incidente del 2 de diciembre.
 */
@Service
public class ConsultarTransferencias {

    private final CuentaRepositorio cuentas;
    private final TransferenciaRepositorio transferencias;

    public ConsultarTransferencias(CuentaRepositorio cuentas, TransferenciaRepositorio transferencias) {
        this.cuentas = cuentas;
        this.transferencias = transferencias;
    }

    public Mono<PaginaTransferencias> consultar(String clienteId, long cuentaId, Cursor despuesDe, int tamano) {
        return cuentas.buscarPorId(cuentaId)
                .filter(cuenta -> cuenta.perteneceA(clienteId))
                .switchIfEmpty(Mono.error(CuentaNoEncontradaException::new))
                // Se pide un elemento de más solo para saber si existe una página siguiente.
                .flatMap(cuenta -> transferencias.buscarPagina(cuentaId, despuesDe, tamano + 1)
                        .collectList()
                        .map(lista -> {
                            boolean hayMas = lista.size() > tamano;
                            List<Transferencia> pagina = hayMas ? lista.subList(0, tamano) : lista;
                            Cursor siguiente = hayMas ? Cursor.despuesDe(pagina.get(pagina.size() - 1)) : null;
                            return new PaginaTransferencias(cuenta, pagina, siguiente);
                        }));
    }
}
