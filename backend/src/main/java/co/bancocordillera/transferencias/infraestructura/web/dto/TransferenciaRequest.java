package co.bancocordillera.transferencias.infraestructura.web.dto;

import co.bancocordillera.transferencias.aplicacion.modelo.SolicitudTransferencia;

import co.bancocordillera.transferencias.dominio.reglas.ReglasTransferencia;
import co.bancocordillera.transferencias.infraestructura.web.validacion.BancoDestinoValido;

import jakarta.validation.constraints.Max;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import jakarta.validation.constraints.Size;

public record TransferenciaRequest(
        @NotBlank(message = "Ingresa la cuenta destino.")
        @Pattern(regexp = ReglasTransferencia.PATRON_CUENTA_DESTINO,
                message = "La cuenta destino debe tener entre 10 y 14 dígitos.")
        String cuentaDestino,

        @NotBlank(message = "Selecciona el banco destino.")
        @BancoDestinoValido
        String bancoDestino,

        @NotNull(message = "Ingresa el monto.")
        @Min(value = ReglasTransferencia.MONTO_MINIMO, message = "El monto mínimo es 1.000 pesos.")
        @Max(value = ReglasTransferencia.MONTO_MAXIMO, message = "El monto máximo es 3.000.000 pesos.")
        Long monto,

        @Size(max = ReglasTransferencia.DESCRIPCION_MAXIMA,
                message = "La descripción admite hasta 40 caracteres.")
        String descripcion) {
    public SolicitudTransferencia aSolicitud() {
        return new SolicitudTransferencia(cuentaDestino, bancoDestino, monto, descripcion);
    }
}
