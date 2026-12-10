package co.bancocordillera.transferencias.aplicacion.modelo;

import co.bancocordillera.transferencias.dominio.modelo.Cuenta;

import co.bancocordillera.transferencias.dominio.modelo.Transferencia;

import java.util.List;

public record PaginaTransferencias(Cuenta cuenta, List<Transferencia> transferencias, Cursor siguiente) {
}
