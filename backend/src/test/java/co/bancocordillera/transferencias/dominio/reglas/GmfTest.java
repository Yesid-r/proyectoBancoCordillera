package co.bancocordillera.transferencias.dominio.reglas;

import org.junit.jupiter.api.Test;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class GmfTest {
    @ParameterizedTest(name = "monto {0} -> GMF {1}")
    @CsvSource({
            "250000, 1000",
            "1000, 4",
            "3000000, 12000",
            "1125, 5",
            "1124, 4",
            "1126, 5"
    })
    void cobraCuatroPorMilRedondeadoAlPesoMasCercano(long monto, long gmfEsperado) {
        assertThat(Gmf.calcular(monto, false)).isEqualTo(gmfEsperado);
    }

    @Test
    void cuentaExentaNoPagaGmf() {
        assertThat(Gmf.calcular(250_000, true)).isZero();
    }
}
