package co.bancocordillera.transferencias.dominio.modelo;

import co.bancocordillera.transferencias.dominio.reglas.NumeroCuenta;

import co.bancocordillera.transferencias.excepciones.CodigoRegla;
import co.bancocordillera.transferencias.excepciones.ReglaNegocioException;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
class CuentaTest {
    private static final LocalDate HOY = LocalDate.of(2026, 12, 9);

    private static Cuenta cuenta(long saldo, boolean exenta, long acumulado, LocalDate fecha) {
        return new Cuenta(1002, "4520001002", "P-1001", saldo, exenta, acumulado, fecha);
    }

    @Test
    void debitaMontoMasGmfYCalculaSaldoPosterior() {
        Debito debito = cuenta(1_000_000, false, 0, null).debitar("7012345678", "0013", 250_000, HOY);

        assertThat(debito.gmf()).isEqualTo(1_000);
        assertThat(debito.totalDebitado()).isEqualTo(251_000);
        assertThat(debito.saldoPosterior()).isEqualTo(749_000);
        assertThat(debito.acumuladoDia()).isEqualTo(250_000);
        assertThat(debito.fechaAcumulado()).isEqualTo(HOY);
    }

    @Test
    void cuentaExentaDebitaSoloElMonto() {
        Debito debito = cuenta(2_500_000, true, 0, null).debitar("7012345678", "0013", 250_000, HOY);

        assertThat(debito.gmf()).isZero();
        assertThat(debito.totalDebitado()).isEqualTo(250_000);
    }

    @Test
    void rechazaSiElSaldoNoCubreMontoMasGmf() {
        assertThatThrownBy(() -> cuenta(1_000_000, false, 0, null).debitar("7012345678", "0013", 1_000_000, HOY))
                .isInstanceOf(ReglaNegocioException.class)
                .extracting("codigo").isEqualTo(CodigoRegla.SALDO_INSUFICIENTE);
    }

    @Test
    void permiteDebitarExactamenteElSaldo() {
        Debito debito = cuenta(251_000, false, 0, null).debitar("7012345678", "0013", 250_000, HOY);

        assertThat(debito.saldoPosterior()).isZero();
    }

    @Test
    void rechazaSiSuperaElLimiteDiario() {
        assertThatThrownBy(() -> cuenta(50_000_000, false, 4_000_000, HOY).debitar("7012345678", "0013", 1_000_001, HOY))
                .isInstanceOf(ReglaNegocioException.class)
                .extracting("codigo").isEqualTo(CodigoRegla.LIMITE_DIARIO_EXCEDIDO);
    }

    @Test
    void permiteLlegarExactamenteAlLimiteDiario() {
        Debito debito = cuenta(50_000_000, false, 4_000_000, HOY).debitar("7012345678", "0013", 1_000_000, HOY);

        assertThat(debito.acumuladoDia()).isEqualTo(5_000_000);
    }

    @Test
    void elAcumuladoDeUnDiaAnteriorNoCuenta() {
        Debito debito = cuenta(50_000_000, false, 5_000_000, HOY.minusDays(1))
                .debitar("7012345678", "0013", 3_000_000, HOY);

        assertThat(debito.acumuladoDia()).isEqualTo(3_000_000);
        assertThat(debito.fechaAcumulado()).isEqualTo(HOY);
    }

    @Test
    void rechazaTransferirALaMismaCuentaDelBancoPropio() {
        assertThatThrownBy(() -> cuenta(1_000_000, false, 0, null).debitar("4520001002", "0001", 10_000, HOY))
                .isInstanceOf(ReglaNegocioException.class)
                .extracting("codigo").isEqualTo(CodigoRegla.MISMA_CUENTA);
    }

    @Test
    void elMismoNumeroEnOtroBancoEsOtraCuenta() {
        Debito debito = cuenta(1_000_000, false, 0, null).debitar("4520001002", "0013", 10_000, HOY);

        assertThat(debito.monto()).isEqualTo(10_000);
    }

    @Test
    void enmascaraConLosUltimosCuatroDigitos() {
        assertThat(NumeroCuenta.enmascarar("7012345678")).isEqualTo("XXXX5678");
    }
}
