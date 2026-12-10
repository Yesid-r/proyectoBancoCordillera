package co.bancocordillera.transferencias.dominio.reglas;

import java.time.ZoneId;

import java.util.Set;

public final class ReglasTransferencia {
    public static final long MONTO_MINIMO = 1_000;
    public static final long MONTO_MAXIMO = 3_000_000;
    public static final long LIMITE_DIARIO = 5_000_000;
    public static final int DESCRIPCION_MAXIMA = 40;
    public static final String PATRON_CUENTA_DESTINO = "^\\d{10,14}$";

    public static final String BANCO_PROPIO = "0001";
    public static final Set<String> BANCOS_DESTINO = Set.of("0001", "0013", "0023", "0051", "0060");

    public static final ZoneId ZONA_BANCO = ZoneId.of("America/Bogota");

    private ReglasTransferencia() {
    }
}
