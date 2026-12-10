package co.bancocordillera.transferencias.dominio;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GmfTest {

    @ParameterizedTest(name = "monto {0} -> GMF {1}")
    @CsvSource({
            "250000, 1000",   // ejemplo del contrato
            "1000, 4",        // monto mínimo
            "3000000, 12000", // monto máximo
            "1125, 5",        // 4,5 sube a 5
            "1124, 4",        // 4,496 baja a 4
            "1126, 5"         // 4,504 sube a 5
    })
    void cobraCuatroPorMilRedondeadoAlPesoMasCercano(long monto, long gmfEsperado) {
        assertThat(Gmf.calcular(monto, false)).isEqualTo(gmfEsperado);
    }

    @Test
    void cuentaExentaNoPagaGmf() {
        assertThat(Gmf.calcular(250_000, true)).isZero();
    }
}
