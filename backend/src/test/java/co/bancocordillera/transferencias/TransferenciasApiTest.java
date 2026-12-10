package co.bancocordillera.transferencias;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.r2dbc.connection.init.ResourceDatabasePopulator;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.reactive.function.client.WebClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import io.r2dbc.spi.ConnectionFactory;
import reactor.core.publisher.Flux;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pruebas del contrato HTTP contra un PostgreSQL real (Testcontainers).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
@Testcontainers
class TransferenciasApiTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    private static final String URL = "/api/v1/cuentas/{cuentaId}/transferencias";

    @Autowired
    WebTestClient http;

    @Autowired
    DatabaseClient db;

    @Autowired
    ConnectionFactory connectionFactory;

    @LocalServerPort
    int puerto;

    @BeforeEach
    void reiniciarDatos() {
        db.sql("DELETE FROM transferencia").then()
                .then(db.sql("DELETE FROM cuenta").then())
                .then(new ResourceDatabasePopulator(new ClassPathResource("data.sql")).populate(connectionFactory))
                .block();
    }

    // ---------- POST: caso exitoso ----------

    @Test
    void registraLaTransferenciaYDebitaMontoMasGmf() {
        registrar(1002, "P-1001", UUID.randomUUID(), cuerpo("7012345678", "0013", 250_000, "Arriendo diciembre"))
                .expectStatus().isCreated()
                .expectHeader().valueEquals("Idempotent-Replayed", "false")
                .expectBody()
                .jsonPath("$.id").isNotEmpty()
                .jsonPath("$.cuentaOrigen").isEqualTo("XXXX1002")
                .jsonPath("$.cuentaDestino").isEqualTo("XXXX5678")
                .jsonPath("$.bancoDestino").isEqualTo("0013")
                .jsonPath("$.monto").isEqualTo(250_000)
                .jsonPath("$.gmf").isEqualTo(1_000)
                .jsonPath("$.totalDebitado").isEqualTo(251_000)
                .jsonPath("$.saldoDisponible").isEqualTo(749_000)
                .jsonPath("$.descripcion").isEqualTo("Arriendo diciembre")
                .jsonPath("$.creadaEn").value(v -> assertThat((String) v).endsWith("-05:00"));

        assertThat(saldo(1002)).isEqualTo(749_000);
    }

    @Test
    void cuentaExentaNoPagaGmf() {
        registrar(1001, "P-1001", UUID.randomUUID(), cuerpo("7012345678", "0013", 250_000, null))
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.gmf").isEqualTo(0)
                .jsonPath("$.totalDebitado").isEqualTo(250_000)
                .jsonPath("$.saldoDisponible").isEqualTo(2_250_000);
    }

    // ---------- Idempotencia ----------

    @Test
    void reintentoConLaMismaClaveDevuelveLaRespuestaOriginalSinDebitarDeNuevo() {
        UUID clave = UUID.randomUUID();
        Map<String, Object> cuerpo = cuerpo("7012345678", "0013", 250_000, "Arriendo");

        JsonNode primera = registrar(1002, "P-1001", clave, cuerpo)
                .expectStatus().isCreated().expectBody(JsonNode.class).returnResult().getResponseBody();
        JsonNode segunda = registrar(1002, "P-1001", clave, cuerpo)
                .expectStatus().isCreated()
                .expectHeader().valueEquals("Idempotent-Replayed", "true")
                .expectBody(JsonNode.class).returnResult().getResponseBody();

        assertThat(segunda).isEqualTo(primera);
        assertThat(saldo(1002)).isEqualTo(749_000);
        assertThat(cantidadTransferencias(1002)).isEqualTo(1);
    }

    @Test
    void mismaClaveConOtroCuerpoResponde409() {
        UUID clave = UUID.randomUUID();
        registrar(1002, "P-1001", clave, cuerpo("7012345678", "0013", 250_000, null)).expectStatus().isCreated();

        registrar(1002, "P-1001", clave, cuerpo("7012345678", "0013", 260_000, null))
                .expectStatus().isEqualTo(409)
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody().jsonPath("$.status").isEqualTo(409);
    }

    @Test
    void reintentosSimultaneosConLaMismaClaveRegistranUnaSolaTransferencia() {
        UUID clave = UUID.randomUUID();
        Map<String, Object> cuerpo = cuerpo("7012345678", "0013", 10_000, null);

        List<String> ids = Flux.range(0, 10)
                .flatMap(i -> cliente().post().uri(URL, 1002)
                        .header("X-Cliente-Id", "P-1001")
                        .header("Idempotency-Key", clave.toString())
                        .bodyValue(cuerpo)
                        .retrieve().bodyToMono(JsonNode.class)
                        .map(r -> r.get("id").asText()), 10)
                .collectList().block();

        assertThat(new HashSet<>(ids)).hasSize(1);
        assertThat(cantidadTransferencias(1002)).isEqualTo(1);
    }

    // ---------- Concurrencia ----------

    @Test
    void transferenciasSimultaneasNuncaDejanElSaldoNegativo() {
        // Cuenta 2001: saldo 350.000; cada transferencia debita 50.000 + 200 de GMF. Solo caben 6.
        List<HttpStatusCode> estados = Flux.range(0, 20)
                .flatMap(i -> cliente().post().uri(URL, 2001)
                        .header("X-Cliente-Id", "P-2001")
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .bodyValue(cuerpo("7012345678", "0013", 50_000, null))
                        .exchangeToMono(r -> r.releaseBody().thenReturn(r.statusCode())), 20)
                .collectList().block();

        assertThat(estados).filteredOn(e -> e.value() == 201).hasSize(6);
        assertThat(estados).filteredOn(e -> e.value() == 422).hasSize(14);
        assertThat(saldo(2001)).isEqualTo(350_000 - 6 * 50_200);
    }

    // ---------- 400 ----------

    @Test
    void datosInvalidosResponden400ConLaListaDeErrores() {
        registrar(1002, "P-1001", UUID.randomUUID(), cuerpo("12", "9999", 500, "x".repeat(41)))
                .expectStatus().isBadRequest()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.type").isEqualTo("urn:cordillera:problema:datos-invalidos")
                .jsonPath("$.title").isNotEmpty()
                .jsonPath("$.detail").isNotEmpty()
                .jsonPath("$.errores[*].campo").value(campos -> assertThat((List<String>) campos)
                        .containsExactly("bancoDestino", "cuentaDestino", "descripcion", "monto"));
    }

    @Test
    void montoSobreElMaximoResponde400() {
        registrar(1002, "P-1001", UUID.randomUUID(), cuerpo("7012345678", "0013", 3_000_001, null))
                .expectStatus().isBadRequest()
                .expectBody().jsonPath("$.errores[0].campo").isEqualTo("monto");
    }

    @Test
    void montoConDecimalesResponde400() {
        http.post().uri(URL, 1002)
                .header("X-Cliente-Id", "P-1001")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"cuentaDestino\":\"7012345678\",\"bancoDestino\":\"0013\",\"monto\":2500.5}")
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody().jsonPath("$.errores[0].campo").isEqualTo("monto");
    }

    @Test
    void sinIdempotencyKeyResponde400() {
        http.post().uri(URL, 1002)
                .header("X-Cliente-Id", "P-1001")
                .bodyValue(cuerpo("7012345678", "0013", 10_000, null))
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody().jsonPath("$.errores[0].campo").isEqualTo("Idempotency-Key");
    }

    @Test
    void idempotencyKeyQueNoEsUuidResponde400() {
        http.post().uri(URL, 1002)
                .header("X-Cliente-Id", "P-1001")
                .header("Idempotency-Key", "abc")
                .bodyValue(cuerpo("7012345678", "0013", 10_000, null))
                .exchange()
                .expectStatus().isBadRequest();
    }

    // ---------- 404 ----------

    @Test
    void cuentaDeOtroClienteResponde404() {
        registrar(2001, "P-1001", UUID.randomUUID(), cuerpo("7012345678", "0013", 10_000, null))
                .expectStatus().isNotFound()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(saldo(2001)).isEqualTo(350_000);
    }

    @Test
    void cuentaInexistenteResponde404() {
        registrar(9999, "P-1001", UUID.randomUUID(), cuerpo("7012345678", "0013", 10_000, null))
                .expectStatus().isNotFound();
    }

    // ---------- 422 ----------

    @Test
    void saldoInsuficienteResponde422() {
        // 350.000 + 1.400 de GMF supera el saldo de 350.000.
        registrar(2001, "P-2001", UUID.randomUUID(), cuerpo("7012345678", "0013", 350_000, null))
                .expectStatus().isEqualTo(422)
                .expectBody()
                .jsonPath("$.codigo").isEqualTo("SALDO_INSUFICIENTE")
                .jsonPath("$.errores[0].campo").isEqualTo("monto");
        assertThat(saldo(2001)).isEqualTo(350_000);
    }

    @Test
    void superarElLimiteDiarioResponde422() {
        registrar(7788, "E-5521", UUID.randomUUID(), cuerpo("7012345678", "0013", 3_000_000, null))
                .expectStatus().isCreated();

        registrar(7788, "E-5521", UUID.randomUUID(), cuerpo("7012345678", "0013", 2_000_001, null))
                .expectStatus().isEqualTo(422)
                .expectBody().jsonPath("$.codigo").isEqualTo("LIMITE_DIARIO_EXCEDIDO");

        registrar(7788, "E-5521", UUID.randomUUID(), cuerpo("7012345678", "0013", 2_000_000, null))
                .expectStatus().isCreated();
    }

    @Test
    void transferirALaMismaCuentaResponde422() {
        registrar(1002, "P-1001", UUID.randomUUID(), cuerpo("4520001002", "0001", 10_000, null))
                .expectStatus().isEqualTo(422)
                .expectBody()
                .jsonPath("$.codigo").isEqualTo("MISMA_CUENTA")
                .jsonPath("$.errores[0].campo").isEqualTo("cuentaDestino");
    }

    // ---------- GET ----------

    @Test
    void consultaPaginadaDeLaMasRecienteALaMasAntigua() {
        for (int i = 1; i <= 5; i++) {
            registrar(1002, "P-1001", UUID.randomUUID(), cuerpo("7012345678", "0013", 1_000 * i, "pago " + i))
                    .expectStatus().isCreated();
        }

        JsonNode pagina1 = consultar(1002, "P-1001", "?tamano=2");
        assertThat(pagina1.at("/cuenta/numero").asText()).isEqualTo("XXXX1002");
        assertThat(pagina1.at("/cuenta/saldoDisponible").asLong()).isEqualTo(1_000_000 - 15_000 - 60);
        assertThat(pagina1.at("/cuenta/exentaGmf").asBoolean()).isFalse();
        assertThat(descripciones(pagina1)).containsExactly("pago 5", "pago 4");
        assertThat(pagina1.get("transferencias").get(0).has("saldoDisponible")).isFalse();
        assertThat(pagina1.get("transferencias").get(0).get("cuentaDestino").asText()).isEqualTo("XXXX5678");

        JsonNode pagina2 = consultar(1002, "P-1001", "?tamano=2&cursor=" + pagina1.get("siguienteCursor").asText());
        assertThat(descripciones(pagina2)).containsExactly("pago 3", "pago 2");

        JsonNode pagina3 = consultar(1002, "P-1001", "?tamano=2&cursor=" + pagina2.get("siguienteCursor").asText());
        assertThat(descripciones(pagina3)).containsExactly("pago 1");
        assertThat(pagina3.get("siguienteCursor").isNull()).isTrue();
    }

    @Test
    void consultaSinTransferenciasDevuelveListaVacia() {
        JsonNode pagina = consultar(1001, "P-1001", "");
        assertThat(pagina.get("transferencias")).isEmpty();
        assertThat(pagina.get("siguienteCursor").isNull()).isTrue();
    }

    @Test
    void consultaDeCuentaAjenaResponde404() {
        http.get().uri(URL, 7788).header("X-Cliente-Id", "P-1001").exchange()
                .expectStatus().isNotFound()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    void tamanoMayorA50Responde400() {
        http.get().uri(URL + "?tamano=51", 1002).header("X-Cliente-Id", "P-1001").exchange()
                .expectStatus().isBadRequest()
                .expectBody().jsonPath("$.errores[0].campo").isEqualTo("tamano");
    }

    @Test
    void cursorInvalidoResponde400() {
        http.get().uri(URL + "?cursor=no-es-un-cursor", 1002).header("X-Cliente-Id", "P-1001").exchange()
                .expectStatus().isBadRequest()
                .expectBody().jsonPath("$.errores[0].campo").isEqualTo("cursor");
    }

    // ---------- utilidades ----------

    private WebTestClient.ResponseSpec registrar(long cuenta, String clienteId, UUID clave, Map<String, Object> cuerpo) {
        return http.post().uri(URL, cuenta)
                .header("X-Cliente-Id", clienteId)
                .header("Idempotency-Key", clave.toString())
                .bodyValue(cuerpo)
                .exchange();
    }

    private JsonNode consultar(long cuenta, String clienteId, String query) {
        return http.get().uri(URL + query, cuenta)
                .header("X-Cliente-Id", clienteId)
                .exchange()
                .expectStatus().isOk()
                .expectBody(JsonNode.class).returnResult().getResponseBody();
    }

    private static Map<String, Object> cuerpo(String destino, String banco, long monto, String descripcion) {
        return descripcion == null
                ? Map.of("cuentaDestino", destino, "bancoDestino", banco, "monto", monto)
                : Map.of("cuentaDestino", destino, "bancoDestino", banco, "monto", monto, "descripcion", descripcion);
    }

    private static List<String> descripciones(JsonNode pagina) {
        return java.util.stream.StreamSupport.stream(pagina.get("transferencias").spliterator(), false)
                .map(t -> t.get("descripcion").asText())
                .toList();
    }

    private WebClient cliente() {
        return WebClient.create("http://localhost:" + puerto);
    }

    private long saldo(long cuentaId) {
        return db.sql("SELECT saldo FROM cuenta WHERE id = :id").bind("id", cuentaId)
                .map(f -> f.get("saldo", Long.class)).one().block();
    }

    private long cantidadTransferencias(long cuentaId) {
        return db.sql("SELECT count(*) AS n FROM transferencia WHERE cuenta_origen_id = :id").bind("id", cuentaId)
                .map(f -> f.get("n", Long.class)).one().block();
    }
}
