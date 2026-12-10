# Registro de decisiones — DS-FS-20261209-ybrf
Inicio: 2026-12-09 19:00 (America/Bogota) · Fin de la Parte 1: 19:22 · Fin: 20:30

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
| S-09 | "Encontrar el formulario como lo dejó" aplica al cambiar de opción del menú dentro de la aplicación, no al recargar la página ni al cerrar la pestaña. | La política prohíbe guardar datos de la transferencia en el almacenamiento del navegador; sin él, la memoria de la aplicación es lo único que puede conservarlos. | Haría falta guardar un borrador en el servidor, asociado a la sesión. |
| S-10 | El cliente no valida saldo suficiente ni límite diario antes de enviar: solo muestra el total a debitar. | El saldo puede cambiar por otro canal entre la carga y el envío; el servidor es la autoridad y su error aparece junto al campo monto. | Agregar un aviso preventivo con el saldo cargado, sin bloquear el envío. |
| S-11 | La sesión es la de P-1001 con la cuenta 1002, fija en el cliente. | El enunciado pide la pantalla para esa cuenta y aclara que no se espera autenticación real. | Leer cliente y cuenta del token y de la ruta. |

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
- **Dónde se ve:** `backend/src/main/java/co/bancocordillera/transferencias/{dominio,aplicacion,excepciones,infraestructura}`.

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
- **Dónde se ve:** `TransferenciaController`, `ManejadorErrores` (ver D-34).

### D-18 Angular 19
- **Tema:** stack
- **Contexto:** El enunciado exige Angular 17 o superior; el equipo tiene Node 20.13.
- **Alternativas consideradas:** Angular 20 (requiere Node 20.19 o superior); Angular 19.
- **Decisión:** Angular 19 con componentes standalone.
- **Por qué:** Es la versión más reciente compatible con el Node instalado.
- **Dónde se ve:** `frontend/package.json`.

### D-19 Estado del formulario en un servicio en memoria
- **Tema:** diseño
- **Contexto:** Producto pide que, al ir a otra opción del menú y volver, el formulario siga como estaba. La política del banco prohíbe guardar datos de la transferencia en localStorage, sessionStorage, IndexedDB, cookies o la URL.
- **Alternativas consideradas:**
  - sessionStorage: sobreviviría a la recarga, pero viola la política.
  - Parámetros en la URL o `history.state`: viola la política (la URL) o se pierde al navegar por el menú.
  - `RouteReuseStrategy` para no destruir el componente: conserva todo, pero mantiene vivo el componente entero y es más difícil de razonar y probar.
  - Un servicio con `providedIn: 'root'` dueño del `FormGroup`.
- **Decisión:** `FormularioTransferenciaEstado` es dueño del `FormGroup`; el componente solo lo muestra.
- **Por qué:** El servicio vive mientras la aplicación esté abierta, así que el formulario (valores, errores y campos tocados) sobrevive al cambio de ruta sin tocar ningún almacenamiento.
- **Consecuencias y trade-offs:** Al recargar la página el formulario se pierde (S-09). Verificado en `app.spec.ts` (navegación de ida y vuelta) y en `nueva-transferencia.component.spec.ts`, que también comprueba que no se llama a `localStorage`, `sessionStorage` ni se crean cookies.
- **Dónde se ve:** `frontend/src/app/transferencias/formulario-transferencia.estado.ts`.

### D-20 Una Idempotency-Key por intención, no por clic
- **Tema:** seguridad
- **Contexto:** En el incidente, el canal mostró «Intenta de nuevo» y el reintento manual llevó una Idempotency-Key nueva: 38 clientes quedaron con transferencias duplicadas (líneas 18 a 21 y 29 del registro).
- **Alternativas consideradas:**
  - Clave nueva por cada clic: reproduce el incidente.
  - Clave fija mientras el formulario esté abierto: un cambio de monto con la misma clave daría 409.
  - Clave atada a la huella de los datos.
- **Decisión:** La clave se genera con `crypto.randomUUID()` la primera vez que se envían unos datos y se reutiliza mientras no cambien (reintentos automáticos, doble clic o reenvío tras un error de red). Se renueva si la persona cambia algún dato, tras un registro exitoso o tras un 409.
- **Por qué:** Reenviar la misma intención nunca cobra dos veces, y una intención distinta nunca choca con la anterior.
- **Consecuencias y trade-offs:** Si la persona quiere hacer a propósito dos transferencias idénticas seguidas, la segunda lleva otra clave porque el éxito de la primera la renueva.
- **Dónde se ve:** `FormularioTransferenciaEstado.claveParaEnviar`.

### D-21 Reintento automático solo del registro, con cancelación
- **Tema:** operación
- **Contexto:** El enunciado exige reintentar el registro hasta 2 veces si no hay respuesta en 3 s. En el incidente, el navegador reintentó también la consulta sin cancelar las peticiones anteriores y multiplicó la carga sobre la base (líneas 06, 11 y 14).
- **Alternativas consideradas:** reintentar todo igual (repite el incidente); no reintentar nada (incumple el requisito); reintentar solo lo idempotente y necesario.
- **Decisión:** El registro usa `timeout(3000)` + `retry` hasta 2 veces, solo ante falta de respuesta, error de red o 503, con la misma clave. Al vencer, el `timeout` cancela la petición HTTP anterior. La consulta tiene un timeout de 5 s, no se reintenta sola y no lanza una nueva si hay otra en curso.
- **Por qué:** Los rechazos del servidor (400, 404, 409, 422) son definitivos y reintentarlos no cambia nada. La consulta no mueve dinero, así que la persona decide si reintenta.
- **Consecuencias y trade-offs:** Si se agotan los reintentos, el mensaje dice que no sabemos si la transferencia quedó registrada y que reenviar es seguro, en lugar de «Intenta de nuevo». Verificado en `transferencias.api.spec.ts`.
- **Dónde se ve:** `frontend/src/app/transferencias/servicios/transferencias.api.ts`.

### D-22 Doble clic: bloqueo por estado y `aria-disabled`
- **Tema:** diseño
- **Contexto:** Un doble clic en Enviar no puede generar dos transferencias.
- **Alternativas consideradas:** atributo `disabled` en el botón (el botón pierde el foco y los lectores de pantalla dejan de anunciarlo); `exhaustMap` sobre un flujo de clics (correcto, pero más difícil de leer); una señal `enviando` que ignora envíos mientras hay uno en curso.
- **Decisión:** Señal `enviando` + `aria-disabled="true"` + texto «Enviando…». Si aun así llegaran dos peticiones, llevarían la misma clave y el servidor registraría una (D-05).
- **Por qué:** Tres capas: la interfaz no envía dos veces, el cliente repite la clave y el servidor deduplica. Verificado con un doble clic que produce una sola petición.
- **Dónde se ve:** `NuevaTransferenciaComponent.enviar`.

### D-23 Validación del cliente como espejo de la del servidor
- **Tema:** diseño
- **Contexto:** La validación debe ser coherente en ambas capas.
- **Alternativas consideradas:** un endpoint que entregue las reglas (más endpoints de los pedidos); generar el cliente desde un contrato OpenAPI (mejor a largo plazo, pero más herramientas para un solo formulario); constantes y mensajes duplicados a propósito.
- **Decisión:** `reglas.ts` replica límites, patrón, lista de bancos, mensajes y la fórmula del GMF de `ReglasTransferencia.java` y `Gmf.java`. Las pruebas del cliente usan los mismos casos de GMF que `GmfTest.java`. El servidor siempre vuelve a validar.
- **Por qué:** Es lo más simple que cumple, y los mensajes son idénticos en ambas capas.
- **Consecuencias y trade-offs:** Hay dos lugares que cambiar; la guía de extensión lo indica paso a paso.
- **Dónde se ve:** `frontend/src/app/core/reglas/reglas.ts`.

### D-24 Errores junto al campo y resumen enfocable
- **Tema:** diseño
- **Contexto:** Los errores del servidor deben mostrarse junto al campo que corresponda, y la pantalla debe cumplir WCAG 2.2 AA (3.3.1 Identificación de errores, 3.3.3 Sugerencias ante errores).
- **Alternativas consideradas:** solo un aviso general (no dice qué corregir); solo errores en línea (en un formulario largo la persona no ve todos).
- **Decisión:** Cada error va debajo de su campo, enlazado con `aria-describedby` y `aria-invalid`. Al enviar con errores aparece un resumen con enlaces a cada campo y el foco pasa a él. Los errores del servidor (`errores[].campo`) se aplican al control con `setErrors({servidor})` y se borran al editar el campo. Los avisos generales usan `role="alert"` y la confirmación `role="status"`.
- **Por qué:** Es el patrón recomendado para formularios accesibles; el resumen se basa en la guía de UI/UX consultada.
- **Dónde se ve:** `nueva-transferencia.component.html`, `NuevaTransferenciaComponent.alFallar`.

### D-25 Monto en un campo de texto numérico
- **Tema:** diseño
- **Contexto:** El monto es un entero en pesos.
- **Alternativas consideradas:** `type="number"` (acepta `e`, `-`, decimales y cambia el valor con la rueda del ratón); un campo con máscara de miles (más código y problemas con lectores de pantalla); texto con `inputmode="numeric"`.
- **Decisión:** `type="text"`, `inputmode="numeric"` y validación de solo dígitos; el valor formateado se ve en el resumen del cobro.
- **Por qué:** Teclado numérico en móvil sin los problemas de `type="number"`.
- **Dónde se ve:** `nueva-transferencia.component.html`, `validarMonto`.

### D-26 Dirección visual y tokens de diseño
- **Tema:** diseño
- **Contexto:** Pantalla bancaria con contraste AA en tema claro y oscuro.
- **Alternativas consideradas:** la paleta dorada y morada que sugirió la herramienta de UI/UX consultada (la misma herramienta desaconseja el morado y no transmite confianza bancaria); una librería de componentes (Angular Material: más peso y menos control del contraste); estilo minimalista con tokens CSS propios.
- **Decisión:** Estilo minimalista suizo, azul marino de marca, azul solo para la acción principal, fuente IBM Plex Sans servida desde la propia aplicación (`@fontsource`, sin Google Fonts), variables CSS con contrastes verificados y tema oscuro por `prefers-color-scheme`. Controles de al menos 48 px de alto y foco visible ámbar.
- **Por qué:** Cumple contraste 4.5:1 en texto y 3:1 en bordes de controles, y no hace peticiones a terceros, lo que en un banco simplifica la política de contenido.
- **Dónde se ve:** `frontend/src/styles.css`.

### D-27 Pruebas del cliente con Karma y revisión con axe-core
- **Tema:** pruebas
- **Contexto:** Se exige una revisión automática de accesibilidad y pruebas con un solo comando.
- **Alternativas consideradas:** Lighthouse o Playwright con axe sobre la aplicación desplegada (más realista, pero requiere backend levantado y más herramientas); Jest (no es el estándar de Angular 19); Karma con Chrome headless y axe-core dentro de las pruebas.
- **Decisión:** Karma + Jasmine (lo que trae Angular 19) y `axe.run` sobre la pantalla completa, con las reglas WCAG 2.0, 2.1 y 2.2 A y AA, en estado inicial y con errores visibles.
- **Por qué:** La revisión de accesibilidad corre con el mismo comando que el resto de pruebas, sin servidores.
- **Consecuencias y trade-offs:** axe detecta cerca de la mitad de los problemas WCAG; el resto (orden de lectura, calidad de los mensajes) requiere revisión manual con lector de pantalla, que no hice (ver "Lo que dejé fuera").
- **Dónde se ve:** `frontend/src/app/app.spec.ts`.

### D-28 El interceptor simula el gateway y un proxy evita CORS
- **Tema:** seguridad
- **Contexto:** Todas las peticiones llegan con `X-Cliente-Id` desde el gateway; en local no hay gateway.
- **Alternativas consideradas:** habilitar CORS en el servicio (abre el API a otros orígenes); un proxy del servidor de desarrollo de Angular.
- **Decisión:** Un interceptor agrega `X-Cliente-Id: P-1001` solo a las rutas `/api/`, y `proxy.conf.json` redirige `/api` a `localhost:8080`.
- **Por qué:** El servicio no necesita CORS, igual que detrás del gateway.
- **Consecuencias y trade-offs:** En producción el interceptor se elimina: el gateway es quien pone el encabezado.
- **Dónde se ve:** `frontend/src/app/core/interceptores/cliente.interceptor.ts`, `frontend/proxy.conf.json`.

### D-29 Lista reciente de 10 en 10 con anuncio y foco
- **Tema:** diseño
- **Contexto:** Lista de transferencias recientes con la opción de ver más.
- **Alternativas consideradas:** desplazamiento infinito (difícil con teclado y lector de pantalla, y oculta el pie de página); paginación numerada (no existe con cursor); botón «Ver más transferencias».
- **Decisión:** Páginas de 10 con un botón. Al cargar más, una región `role="status"` anuncia cuántas llegaron y el foco pasa a la primera nueva. El total debitado lleva texto solo para lectores de pantalla («Total debitado:»).
- **Por qué:** Es predecible con teclado y deja a la persona leyendo donde siguen los datos nuevos.
- **Dónde se ve:** `transferencias.page.html`, `TransferenciasPage.anunciarNuevas`.

### D-30 Pool de conexiones precalentado
- **Tema:** rendimiento
- **Contexto:** En la primera medición, el 7 % de los registros respondió 503: el pool arrancaba con 5 conexiones y, bajo carga, crear las demás a través del reenvío de puertos de Docker superaba los 2 s de espera. El mismo efecto hizo fallar un arranque del servicio.
- **Alternativas consideradas:** subir la espera máxima a más de 3 s (el canal ya se habría rendido); un pool más grande (el incidente mostró que solo traslada la carga a la base, l.26); crear todas las conexiones al iniciar.
- **Decisión:** `initial-size` = `min-idle` = `max-size` = 20 y `max-create-connection-time` de 5 s, separado de la espera de 2 s por una conexión libre.
- **Por qué:** Bajo carga nunca se paga la creación de una conexión dentro del tiempo de una petición.
- **Consecuencias y trade-offs:** 20 conexiones abiertas siempre por instancia; con muchas instancias hay que cuidar el `max_connections` de PostgreSQL.
- **Dónde se ve:** `backend/src/main/resources/application.yml`, commit `perf(backend): pool R2DBC precalentado`.

### D-31 Medición de rendimiento con k6 y tres escenarios
- **Tema:** pruebas
- **Contexto:** Se exige p95 ≤ 300 ms en la consulta y ≤ 400 ms en el registro, con 20 peticiones concurrentes y la cuenta 7788 cargada con al menos 100.000 transferencias.
- **Alternativas consideradas:** una prueba de JUnit con `Flux.range` (sin herramientas extra, pero mide desde dentro de la JVM y reporta percentiles a mano); Gatling (más pesado de configurar); k6 en Docker (no requiere instalación y reporta p95 con umbrales que fallan la ejecución).
- **Decisión:** `perf/medir.sh` carga la semilla (`perf/semilla-7788.sql`: 100.000 transferencias en la 7788 repartidas en un año y 20 cuentas de prueba 9001 a 9020 de la misma empresa) y ejecuta `perf/carga.js` con 20 usuarios por escenario durante 30 s: consulta (50 % primera página y 50 % páginas profundas con cursor al azar), registro desde 20 cuentas distintas y registro de los 20 usuarios sobre la misma cuenta.
- **Por qué:** El enunciado pide 20 peticiones concurrentes sin decir que sean sobre la misma cuenta. Medí el caso típico (cuentas distintas) contra el umbral, y el peor caso (misma cuenta) como dato, para no ocultarlo.
- **Resultados** (105.797 transferencias en la 7788; `perf/resultados.txt`):

  | Escenario | p95 | Meta | Errores |
  |---|---|---|---|
  | Consulta | 142 ms | ≤ 300 ms ✅ | 0 % |
  | Registro desde cuentas distintas | 164 ms | ≤ 400 ms ✅ | 0 % |
  | Registro de 20 usuarios sobre la misma cuenta | 2,01 s | sin meta ⚠️ | 6,9 % (503) |

- **Consecuencias y trade-offs:** Entorno de desarrollo (Docker Desktop en Windows), no de producción (RIESGOS R-10). El peor caso queda como riesgo abierto (R-01).
- **Dónde se ve:** `perf/`.

### D-32 No reescribí el débito como una sentencia atómica
- **Tema:** proceso
- **Contexto:** El peor caso de la medición (20 usuarios sobre la misma cuenta) no cumple 400 ms, porque el bloqueo de la fila se mantiene durante 5 viajes a la base.
- **Alternativas consideradas:** reescribir el registro como `UPDATE … WHERE saldo >= … RETURNING` + `INSERT` en una sola sentencia (el bloqueo duraría solo lo que tarda la base, pero las reglas pasarían en parte al SQL y había que rehacer y volver a probar el caso de uso a 30 minutos del cierre); dejar el diseño de D-04, medirlo y documentarlo.
- **Decisión:** Mantener D-04 y documentar el riesgo con su mitigación y cómo verificarla.
- **Por qué:** El requisito medido se cumple, el saldo y la idempotencia siguen correctos bajo contención (el 503 se reintenta con la misma clave sin duplicar) y un cambio grande sin tiempo para probarlo era más riesgoso que el problema.
- **Consecuencias y trade-offs:** Deuda explícita: RIESGOS R-01.
- **Dónde se ve:** `RIESGOS.md`.

### D-33 Código organizado por capa y tipo, sin comentarios
- **Tema:** diseño
- **Contexto:** Revisión del equipo: había clases sueltas en la raíz de cada capa, excepciones repartidas en tres paquetes y comentarios que explicaban lo que el código debería decir por sí mismo.
- **Alternativas consideradas:** organizar por funcionalidad (`transferencias/` con todo dentro: más cohesión, pero con una sola funcionalidad no aporta y mezcla capas); mantener los paquetes planos por capa (menos carpetas, pero clases de distinta naturaleza juntas); subpaquetes por tipo dentro de cada capa y un paquete único de excepciones.
- **Decisión:** Backend: `dominio/{modelo,reglas}`, `aplicacion/{casosuso,modelo,puertos}`, `excepciones/` e `infraestructura/{config,persistencia,web/{controlador,dto,validacion}}`. Frontend: `core/{modelos,reglas,formato,interceptores,sesion}` y `transferencias/{componentes,paginas,servicios}`. Sin comentarios: el porqué de cada decisión está en este documento, y en el código lo dicen los nombres (por ejemplo `redondearAlPesoMasCercano` o `ahoraConLaPrecisionDeLaBase`).
- **Por qué:** Quien llega al proyecto encuentra cada pieza por su tipo, y las excepciones de todas las capas están en un solo lugar.
- **Consecuencias y trade-offs:** Las clases que antes eran de paquete ahora son públicas para cruzar subpaquetes. El paquete `excepciones` no depende de ninguna otra capa, así que el dominio puede usarlo sin romper la regla de dependencias.
- **Dónde se ve:** `backend/src/main/java/co/bancocordillera/transferencias/`, `frontend/src/app/`.

### D-34 Logs en los bordes con id de petición, no en todas partes
- **Tema:** operación
- **Contexto:** Hay que saber qué le pasó a cada petición sin llenar los logs de ruido ni filtrar datos sensibles. El registro del incidente sirvió para reconstruirlo porque cada línea tenía `reqId`, estado y duración.
- **Alternativas consideradas:**
  - Logs en cada método, incluido el dominio: mucho ruido, costo de rendimiento, más riesgo de filtrar datos, y el dominio dejaría de ser código puro.
  - Logs dentro de los casos de uso: requieren pasar el id de petición por el contexto de Reactor (en WebFlux no sirve el `ThreadLocal` del MDC), lo que ata la capa de aplicación a HTTP.
  - Logs en los adaptadores web, que tienen la petición y su id.
- **Decisión:**
  1. Un `WebFilter` (`RegistroDePeticiones`) escribe una línea por petición: `reqId`, método, ruta, estado y duración, o `cancelada_por_el_cliente` si el cliente se desconecta.
  2. `X-Request-Id`: se respeta el que envía el gateway (si tiene formato válido) o se usa el id de WebFlux, y se devuelve en la respuesta para que soporte cruce un reclamo con el log.
  3. Eventos de negocio con nivel según su gravedad: `transferencia_registrada` y `transferencia_repetida` (info, en el controlador), `transferencia_rechazada` con su código (info), `idempotencia_en_conflicto` (warn), `servicio_no_disponible` con la causa real —`espera_de_conexion_agotada`, `timeout_de_sentencia` o `timeout_de_bloqueo`— (warn) y `error_no_controlado` con la traza (error).
  4. Formato `clave=valor`, fácil de filtrar. Solo el id interno de la cuenta y las cuentas enmascaradas; nunca montos, descripciones ni números completos.
- **Por qué:** Con una línea por petición y los eventos de negocio se reconstruye cualquier caso. El caso de uso queda libre de logging, que es infraestructura.
- **Consecuencias y trade-offs:** "Cuándo pasa algo" sigue necesitando métricas y alertas (p95, 503 por minuto, uso del pool), que no implementé. La clasificación de la causa del 503 no tiene prueba automatizada: provocar cada timeout de forma determinista en la prueba es costoso. Las pruebas `elRegistroQuedaEnElLogConSuIdDePeticionYLasCuentasEnmascaradas` y `losRechazosQuedanEnElLogConSuCodigo` verifican los eventos y que el log no contenga números de cuenta completos, montos ni descripciones.
- **Dónde se ve:** `infraestructura/web/observabilidad/`, `TransferenciaController`, `ManejadorErrores`.

## Qué probé, qué no y por qué

| Qué | Cómo | Resultado |
|---|---|---|
| Reglas de negocio (GMF, exentas, límite diario, cambio de día, saldo, misma cuenta) | 17 pruebas unitarias del dominio, sin Spring ni base | Pasan |
| Contrato HTTP: 201, 400 con `errores`, 404, 409, los tres 422, encabezados faltantes o inválidos, monto con decimales | 21 pruebas de integración contra PostgreSQL real (Testcontainers) | Pasan |
| Concurrencia: saldo nunca negativo | 20 POST simultáneos sobre la cuenta 2001 | Exactamente 6 registradas, saldo 48.800 |
| Idempotencia bajo concurrencia | 10 POST simultáneos con la misma clave | 1 transferencia |
| Paginación por cursor | Tres páginas encadenadas, orden y fin de la lista | Pasan |
| Cliente: reglas espejo, reintentos con la misma clave y cancelación, no reintentar rechazos, doble clic, errores del servidor junto al campo, resumen enfocable, formulario conservado al navegar, sin almacenamiento del navegador | 20 pruebas con Karma en Chrome headless | Pasan |
| Logs: id de petición, eventos y ausencia de datos sensibles | 3 pruebas de integración que capturan la salida del log | Pasan |
| Accesibilidad WCAG 2.2 AA automática | axe-core sobre la pantalla completa, en estado inicial y con errores | 0 violaciones |
| Rendimiento | k6, ver D-31 | Cumple en consulta y registro; peor caso documentado |
| Diseño responsivo | Capturas en escritorio y a 375 px, tema claro y oscuro | Revisado a ojo; corregí dos detalles |

Todo lo automatizado corre con `./pruebas.sh`; el rendimiento, con `./perf/medir.sh`.

**Lo que no probé:**
- **Lector de pantalla y navegación solo con teclado de punta a punta:** no hubo tiempo. axe cubre una parte de WCAG (RIESGOS R-09).
- **Edge y Firefox:** las pruebas corren solo en Chrome. El código no usa nada exclusivo de Chrome, pero no lo verifiqué (R-09).
- **Cambio de día real del límite diario** con el reloj fijado a las 23:59 y 00:00 de Bogotá en una prueba de integración: solo está la prueba unitaria (R-05).
- **Rendimiento con 2,4 millones de filas y en un entorno como el de producción** (R-10).
- **Pruebas de extremo a extremo** con navegador real contra el servicio (Playwright o Cypress): verifiqué el flujo a mano y con capturas.

## Lo que dejé fuera y por qué
- Revisión manual con lector de pantalla (NVDA o JAWS) y prueba manual en Edge y Firefox: no alcanzó el tiempo. La revisión automática con axe cubre solo parte de WCAG; las pruebas corren en Chrome.
- Débito en una sola sentencia atómica para cuentas con muchos usuarios concurrentes (D-32, R-01).
- Pools separados para consulta y registro (R-02): los timeouts mitigan, pero no aíslan.
- Autenticación real, despliegue en la nube y más endpoints o pantallas: el enunciado los excluye.
- Total de registros y "ir a la última página" en la consulta: se quitaron a propósito porque causaron el incidente (D-08).

## Si tuviera más tiempo
- Expirar las Idempotency-Key (por ejemplo, a las 24 horas) para que el índice único no crezca sin límite.
- Separar los pools de conexiones de consulta y de registro (bulkhead), para que una consulta lenta nunca deje sin conexiones al registro.
- Migraciones con Flyway.
- Débito atómico (R-01) y volver a medir el escenario `registro_misma_cuenta` hasta cumplir 400 ms.
- Aviso al recargar con el formulario a medio llenar (R-08).
- Pruebas de extremo a extremo con Playwright en Chrome, Edge y Firefox, con axe incluido.
- Generar el cliente de la API desde un contrato OpenAPI para eliminar la duplicación de reglas (R-04).
