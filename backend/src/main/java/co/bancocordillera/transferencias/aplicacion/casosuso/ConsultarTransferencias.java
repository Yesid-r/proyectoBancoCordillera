package co.bancocordillera.transferencias.aplicacion.casosuso;

import co.bancocordillera.transferencias.aplicacion.modelo.Cursor;

import co.bancocordillera.transferencias.aplicacion.modelo.PaginaTransferencias;
import co.bancocordillera.transferencias.aplicacion.puertos.CuentaRepositorio;

import co.bancocordillera.transferencias.aplicacion.puertos.TransferenciaRepositorio;
import co.bancocordillera.transferencias.dominio.modelo.Transferencia;

import co.bancocordillera.transferencias.excepciones.CuentaNoEncontradaException;

import java.util.List;

import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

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
