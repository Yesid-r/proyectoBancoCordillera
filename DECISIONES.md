# Registro de decisiones — DS-FS-20261209-ybrf
Inicio: 2026-12-09 19:00 (America/Bogota) · Fin de la Parte 1: 19:22 · Fin: <pendiente>

## Supuestos
| # | Supuesto | Por qué lo asumí | Qué cambiaría si es falso |
|---|---|---|---|
| S-01 | El "día" del límite diario se calcula en la zona horaria America/Bogota. | El banco es colombiano y el cliente percibe el día en hora local. | Habría que parametrizar la zona y recalcular el acumulado con la nueva frontera del día. |
| S-02 | El límite diario suma solo el monto transferido, sin el GMF. | El glosario dice "la suma de lo transferido"; el GMF es un impuesto, no algo transferido. | Sumar `totalDebitado` en lugar de `monto` en `Cuenta.debitar`. |
| S-03 | MISMA_CUENTA aplica cuando la cuenta destino tiene el mismo número que la de origen **y** el banco es 0001 (Banco Cordillera). | El mismo número en otro banco es otra cuenta. | Quitar la condición del banco en `Cuenta.debitar`. |
| S-04 | Una petición rechazada (400, 404, 422) no queda asociada a su Idempotency-Key: un reintento se evalúa de nuevo. | Solo se guarda la idempotencia de lo que movió dinero; si el cliente consigna y reintenta, debe poder transferir. | Guardar también las respuestas de error por clave, con un tiempo de vida. |
| S-05 | La respuesta repetida por idempotencia es la original completa (201 y mismo cuerpo, incluido el `saldoDisponible` de ese momento) y lleva el encabezado `Idempotent-Replayed: true`. | El contrato pide "la respuesta original". | Responder 200 o recalcular el saldo actual. |
| S-06 | Si falta `X-Cliente-Id` se responde 400. | El gateway siempre lo envía; si falta, la petición no vino por el gateway o está mal formada. | Responder 401 si el banco lo trata como falta de autenticación. |
| S-07 | La descripción se guarda sin espacios al inicio ni al final, y una descripción vacía se guarda como nula. | Evita descripciones "en blanco" en la lista del cliente. | Guardar el texto tal cual. |
| S-08 | El cursor de paginación puede viajar en la URL. | Solo contiene fecha e id interno de la última transferencia entregada, no cuentas, montos ni descripciones, que es lo que prohíbe la política. | Enviarlo cifrado o en un encabezado. |

## Decisiones

### D-01 PostgreSQL en contenedor Docker como base de datos
- **Tema:** stack
- **Contexto:** El enunciado permite H2 en memoria o PostgreSQL en contenedor. El incidente del 2 de diciembre es un problema de planes de consulta, índices y concurrencia.
- **Alternativas consideradas:**
  - H2 en memoria: cero instalación, pero su planificador, sus bloqueos y su rendimiento no representan producción; las mediciones de p95 serían poco creíbles.
  - PostgreSQL en Docker: requiere Docker, pero el comportamiento de índices, `SELECT … FOR UPDATE` y `EXPLAIN` es el mismo que en un entorno real.
- **Decisión:** PostgreSQL 16 en Docker (docker compose), expuesto en el puerto 5433 del host.
- **Por qué:** Las verificaciones de rendimiento (p95 ≤ 300 ms con 100.000 transferencias) y de concurrencia (saldo nunca negativo) solo son significativas en el motor real.
- **Consecuencias y trade-offs:** Quien ejecute la prueba necesita Docker. Las pruebas automatizadas también lo necesitan. Puerto 5433 porque el 5432 suele estar ocupado por instalaciones locales.
- **Dónde se ve:** `docker-compose.yml`.

### D-02 Spring Boot 3.5.16
- **Tema:** stack
- **Contexto:** El enunciado exige Spring Boot 3; Spring Initializr ya solo ofrece la 4.
- **Alternativas consideradas:** Spring Boot 4 (más nuevo, pero incumple el requisito); una 3.x anterior (sin correcciones recientes).
- **Decisión:** La última 3.x publicada (3.5.16), con `pom.xml` escrito a mano y Java 17 como nivel de compilación.
- **Por qué:** Cumple el requisito con la versión más corregida de la línea 3.
- **Consecuencias y trade-offs:** Hay que migrar a la 4 cuando el banco lo decida.
- **Dónde se ve:** `backend/pom.xml`.

### D-03 Arquitectura por capas con dependencias hacia el dominio (puertos y adaptadores ligeros)
- **Tema:** arquitectura
- **Contexto:** El corte debe poder extenderlo el equipo, incluido un desarrollador junior.
- **Alternativas consideradas:**
  - Capas clásicas controller → service → repository de Spring Data: menos archivos, pero las reglas quedan mezcladas con R2DBC y HTTP.
  - Hexagonal completa (puertos de entrada, mapeadores por capa, módulos Maven separados): aislamiento total, pero demasiada ceremonia para 2 endpoints.
  - Hexagonal ligera: `dominio` (Java puro), `aplicacion` (casos de uso y puertos), `infraestructura` (web, persistencia, config).
- **Decisión:** Hexagonal ligera.
- **Por qué:** Las reglas de dinero (GMF, límite, saldo, misma cuenta) se prueban sin Spring ni base de datos (`CuentaTest`, `GmfTest`), y la persistencia se puede cambiar sin tocarlas.
- **Consecuencias y trade-offs:** Los casos de uso usan `@Service` y `TransactionalOperator` de Spring; acepto esa dependencia para no escribir una abstracción de transacciones propia.
- **Dónde se ve:** `backend/src/main/java/co/bancocordillera/transferencias/{dominio,aplicacion,infraestructura}`.

### D-04 Bloqueo pesimista de la cuenta (`SELECT … FOR UPDATE`) para la concurrencia
- **Tema:** datos
- **Contexto:** Web y móvil pueden transferir desde la misma cuenta a la vez; el saldo nunca puede quedar negativo y el límite diario no puede superarse por una carrera.
- **Alternativas consideradas:**
  - `UPDATE … SET saldo = saldo - :total WHERE saldo >= :total` atómico: sin bloqueo explícito, pero las reglas (límite diario, GMF) terminan escritas en SQL y duplicadas.
  - Bloqueo optimista con columna de versión: sin esperas, pero con reintentos ante conflicto, frecuentes en cuentas empresariales con varios usuarios.
  - `SELECT … FOR UPDATE` dentro de la transacción y reglas en `Cuenta.debitar`.
- **Decisión:** `FOR UPDATE` + reglas en el dominio. `CHECK (saldo >= 0)` en la tabla como red de seguridad.
- **Por qué:** Las reglas viven en un solo lugar y se prueban unitariamente; el bloqueo dura milisegundos (una lectura, un update y un insert).
- **Consecuencias y trade-offs:** Las transferencias de una misma cuenta se atienden en serie; con `lockTimeout` de 1 s, una espera mayor responde 503 en vez de retener la conexión. Verificado: 20 POST simultáneos sobre la cuenta 2001 producen exactamente 6 transferencias y saldo 48.800 (`transferenciasSimultaneasNuncaDejanElSaldoNegativo`).
- **Dónde se ve:** `R2dbcCuentaRepositorio.bloquearPorId`, `RegistrarTransferencia`, `schema.sql`.

### D-05 Idempotencia en la misma fila de la transferencia
- **Tema:** patrón
- **Contexto:** El canal reintenta con la misma Idempotency-Key si no recibe respuesta en 3 s; el incidente dejó 38 clientes con transferencias duplicadas.
- **Alternativas consideradas:**
  - Tabla de idempotencia aparte con la respuesta serializada: más general, pero otra escritura y otra tabla que limpiar.
  - Redis o caché: rápido, pero otra pieza de infraestructura y sin atomicidad con el débito.
  - Columnas `idempotency_key` + `hash_solicitud` en `transferencia` con `UNIQUE (cliente_id, idempotency_key)`.
- **Decisión:** Columnas en `transferencia`, consultadas después de bloquear la cuenta y dentro de la misma transacción del débito.
- **Por qué:** El débito y el registro de la clave son atómicos: o quedan los dos o ninguno. Como la búsqueda ocurre con la cuenta bloqueada, dos reintentos simultáneos se ven en serie y el segundo encuentra la transferencia del primero. El hash SHA-256 de (cuenta, destino, banco, monto, descripción) distingue "mismo reintento" (devuelve la original) de "otra intención con la misma clave" (409).
- **Consecuencias y trade-offs:** Las claves no expiran (ver "Si tuviera más tiempo"). Se guarda `saldo_posterior` para poder devolver la respuesta original. Verificado con 10 reintentos simultáneos de la misma clave: una sola transferencia.
- **Dónde se ve:** `RegistrarTransferencia`, `SolicitudTransferencia.huella`, `schema.sql`.

### D-06 Límite diario como acumulado en la cuenta
- **Tema:** rendimiento
- **Contexto:** Hay que saber cuánto se ha transferido hoy desde la cuenta en cada registro.
- **Alternativas consideradas:**
  - `SUM(monto)` de las transferencias del día: sin columnas extra, pero en cuentas con millones de transferencias es una consulta más en el camino crítico, y necesita su propio índice.
  - Columnas `acumulado_dia` y `fecha_acumulado` en `cuenta`, actualizadas en el mismo `UPDATE` del saldo.
- **Decisión:** Acumulado en la cuenta; si `fecha_acumulado` no es hoy, el acumulado cuenta como 0.
- **Por qué:** Costo constante y protegido por el mismo bloqueo de la fila.
- **Consecuencias y trade-offs:** Un dato derivado que debe mantenerse; si otro sistema debita la cuenta para transferencias, también debe actualizarlo.
- **Dónde se ve:** `Cuenta.transferidoEn`, `Cuenta.debitar`, `R2dbcCuentaRepositorio.aplicarDebito`.

### D-07 Montos como enteros `long` y GMF con aritmética entera
- **Tema:** diseño
- **Contexto:** Los montos son pesos sin centavos; el GMF se redondea al peso más cercano.
- **Alternativas consideradas:** `BigDecimal` (preciso, pero innecesario sin centavos y más verboso); `double` (descartado: error de redondeo en dinero); `long`.
- **Decisión:** `long` en Java y `BIGINT` en la base; GMF = `(monto × 4 + 500) / 1000`, o 0 si la cuenta está exenta.
- **Por qué:** Exacto, simple y rápido. Sumar 500 antes de dividir por 1.000 redondea las mitades hacia arriba (1.125 → 4,5 → 5).
- **Consecuencias y trade-offs:** Si un día hay centavos, hay que migrar a `BigDecimal`.
- **Dónde se ve:** `Gmf`, `GmfTest`.

### D-08 Paginación keyset (cursor) sin total de registros
- **Tema:** rendimiento
- **Contexto:** La cuenta 7788 tiene más de 2,4 millones de transferencias. La versión anterior paginaba con `pagina`/`tamano`, hacía `count(*)` (8,1 s) y `OFFSET` (19,4 s para la última página), y eso causó el incidente.
- **Alternativas consideradas:**
  - `pagina`/`tamano` con `OFFSET` y total: la que falló; el costo crece con la profundidad de la página.
  - `OFFSET` sin total: elimina el `count(*)`, pero las páginas profundas siguen recorriendo millones de filas.
  - Keyset: la página siguiente empieza después de la última `(creada_en, id)` entregada.
- **Decisión:** Keyset con parámetros `cursor` (opaco, base64url de fecha en microsegundos e id) y `tamano` (1 a 50, por defecto 20). Respuesta: `{cuenta, transferencias, siguienteCursor}`. Índice `(cuenta_origen_id, creada_en DESC, id DESC)`.
- **Por qué:** Cada página cuesta lo mismo sin importar cuántas transferencias tenga la cuenta, porque se lee directamente del índice en el orden pedido. El `id` desempata transferencias con la misma fecha.
- **Consecuencias y trade-offs:** No hay "ir a la página N" ni "última página" ni total. La pantalla solo necesita "ver más", que es lo que pide el enunciado.
- **Dónde se ve:** `ConsultarTransferencias`, `Cursor`, `R2dbcTransferenciaRepositorio.buscarPagina`, `schema.sql`.

### D-09 El GET incluye un resumen de la cuenta
- **Tema:** diseño
- **Contexto:** La pantalla necesita el saldo disponible y saber si la cuenta está exenta de GMF para mostrar el total antes de enviar, pero el enunciado pide solo 2 endpoints.
- **Alternativas consideradas:** un tercer endpoint `GET /cuentas/{id}` (fuera de alcance); calcular el GMF solo en el servidor (la persona no vería el total antes de enviar).
- **Decisión:** El GET responde `cuenta: {id, numero (enmascarado), saldoDisponible, exentaGmf}` junto a la página.
- **Por qué:** Una sola llamada carga la pantalla; el costo es una lectura por clave primaria.
- **Consecuencias y trade-offs:** El resumen viaja también en las páginas siguientes; es pequeño y se mantiene actualizado.
- **Dónde se ve:** `PaginaTransferenciasResponse`.

### D-10 404 tanto para cuenta inexistente como para cuenta ajena
- **Tema:** seguridad
- **Contexto:** Una persona solo consulta y opera sus propias cuentas.
- **Alternativas consideradas:** 403 para cuenta ajena (revela que la cuenta existe y permite enumerarlas); 404 en ambos casos.
- **Decisión:** 404 en ambos casos, con el mismo mensaje, como define el contrato.
- **Por qué:** No revela qué cuentas existen.
- **Dónde se ve:** `CuentaNoEncontradaException`, `RegistrarTransferencia`, `ConsultarTransferencias`.

### D-11 Errores RFC 9457 con `errores` también en los 422
- **Tema:** diseño
- **Contexto:** La pantalla debe mostrar los errores del servidor junto al campo que corresponda.
- **Alternativas consideradas:** que el cliente traduzca cada `codigo` de 422 a un campo (acopla el cliente a cada regla); que el servidor indique el campo.
- **Decisión:** 400 y 422 traen `errores: [{campo, mensaje}]`; los 422 traen además `codigo`. SALDO_INSUFICIENTE y LIMITE_DIARIO_EXCEDIDO se asocian a `monto` y MISMA_CUENTA a `cuentaDestino`. `type` usa URN propias (`urn:cordillera:problema:…`) en lugar de URL que no existen.
- **Por qué:** El cliente muestra cualquier error con un solo mecanismo genérico, y una regla nueva no obliga a cambiar el cliente.
- **Consecuencias y trade-offs:** El servidor conoce los nombres de los campos del formulario, que son los mismos del contrato JSON.
- **Dónde se ve:** `ManejadorErrores`.

### D-12 Timeouts de sentencia, de bloqueo y de pool
- **Tema:** operación
- **Contexto:** En el incidente, consultas de 8 a 19 s retuvieron las 10 conexiones del pool y los POST esperaron hasta 4,1 s por una conexión.
- **Alternativas consideradas:** sin límites (la situación del incidente); aumentar el pool (el incidente muestra que solo trasladó la saturación a la CPU de la base); limitar el tiempo de cada recurso.
- **Decisión:** `statementTimeout` 2 s, `lockTimeout` 1 s y `max-acquire-time` del pool 2 s. Si se superan, la respuesta es 503 problem+json invitando a reintentar con la misma Idempotency-Key.
- **Por qué:** Ninguna petición retiene una conexión más tiempo del que el canal está dispuesto a esperar (3 s), y el reintento es seguro gracias a la idempotencia.
- **Consecuencias y trade-offs:** Una consulta legítima que tarde más de 2 s falla en vez de completarse; con el índice keyset no debería ocurrir. No separé pools de lectura y escritura (ver "Si tuviera más tiempo").
- **Dónde se ve:** `application.yml`, `ManejadorErrores.noDisponible`.

### D-13 Deserialización estricta del monto
- **Tema:** seguridad
- **Contexto:** Por defecto Jackson convierte `2500.5` en `2500` y `"250000"` en `250000`.
- **Alternativas consideradas:** aceptar la conversión (un cliente defectuoso transfiere un monto distinto al que mostró); rechazarla.
- **Decisión:** `accept-float-as-int: false` y `allow-coercion-of-scalars: false`; esos casos responden 400 con el campo `monto`.
- **Por qué:** En dinero es preferible rechazar que adivinar.
- **Dónde se ve:** `application.yml`, prueba `montoConDecimalesResponde400`.

### D-14 `DatabaseClient` con SQL explícito en lugar de repositorios de Spring Data
- **Tema:** datos
- **Contexto:** Las consultas críticas son `FOR UPDATE` y la paginación keyset con comparación de filas.
- **Alternativas consideradas:** `ReactiveCrudRepository` con `@Query` (menos código de mapeo, pero las entidades del dominio quedarían anotadas con Spring Data); `DatabaseClient`.
- **Decisión:** `DatabaseClient` con SQL explícito en los adaptadores.
- **Por qué:** El SQL que importa para el rendimiento queda visible y revisable, y el dominio no depende de anotaciones de persistencia.
- **Consecuencias y trade-offs:** Mapeo de filas manual.
- **Dónde se ve:** `infraestructura/persistencia`.

### D-15 Esquema con `schema.sql` y `spring.sql.init` en lugar de Flyway
- **Tema:** operación
- **Contexto:** Hay que crear 2 tablas y cargar 4 cuentas al iniciar.
- **Alternativas consideradas:** Flyway o Liquibase (versionado de migraciones, pero requieren un driver JDBC adicional junto a R2DBC); `schema.sql` idempotente (`IF NOT EXISTS`, `ON CONFLICT DO NOTHING`).
- **Decisión:** `schema.sql` + `data.sql`.
- **Por qué:** Suficiente para un corte de prueba y sin dependencias bloqueantes extra.
- **Consecuencias y trade-offs:** No hay historial de migraciones; en producción se usaría Flyway.
- **Dónde se ve:** `backend/src/main/resources`.

### D-16 Pruebas de integración con Testcontainers
- **Tema:** pruebas
- **Contexto:** Las reglas de concurrencia, idempotencia y paginación dependen del comportamiento real de PostgreSQL.
- **Alternativas consideradas:** H2 solo para pruebas (rápido, pero distinto de producción: bloqueos y comparación de filas); mocks de los repositorios (no prueban el SQL); Testcontainers.
- **Decisión:** Testcontainers con `postgres:16-alpine` y `@ServiceConnection`; cada prueba parte de los datos iniciales.
- **Por qué:** Prueba el contrato HTTP completo contra el motor real con un solo comando (`./mvnw test`).
- **Consecuencias y trade-offs:** Las pruebas necesitan Docker y tardan ~80 s.
- **Dónde se ve:** `TransferenciasApiTest`.

### D-17 Logs sin datos sensibles
- **Tema:** seguridad
- **Contexto:** La política exige que las cuentas destino se escriban enmascaradas en los logs.
- **Alternativas consideradas:** registrar el objeto completo (filtra datos); un filtro de logback que enmascare por patrón (frágil); registrar solo campos elegidos y enmascarados.
- **Decisión:** Una línea por transferencia con id, cuentas enmascaradas y banco; sin montos ni descripciones. Los errores al cliente nunca incluyen detalles internos.
- **Dónde se ve:** `RegistrarTransferencia`, `ManejadorErrores`.

### D-18 Angular 19
- **Tema:** stack
- **Contexto:** El enunciado exige Angular 17 o superior; el equipo tiene Node 20.13.
- **Alternativas consideradas:** Angular 20 (requiere Node 20.19 o superior); Angular 19.
- **Decisión:** Angular 19 con componentes standalone.
- **Por qué:** Es la versión más reciente compatible con el Node instalado.
- **Dónde se ve:** `frontend/package.json`.

## Lo que dejé fuera y por qué

## Si tuviera más tiempo
- Expirar las Idempotency-Key (por ejemplo, a las 24 horas) para que el índice único no crezca sin límite.
- Separar los pools de conexiones de consulta y de registro (bulkhead), para que una consulta lenta nunca deje sin conexiones al registro.
- Migraciones con Flyway.
