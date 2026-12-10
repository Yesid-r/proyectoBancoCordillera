# Análisis del incidente del 2 de diciembre

**Qué pasó:** de 09:14 a 09:47 (hora de Colombia), el 61 % de los registros de transferencia de **todos** los clientes tardó más de 3 s o respondió 503 (línea 25), y 38 clientes quedaron con transferencias duplicadas (línea 29). El servicio se recuperó en 90 s cuando se apagó la consulta de banca empresarial (líneas 27 y 28).

Las referencias `l.NN` son líneas del registro del enunciado (sección 4.1).

## 1. Cadena de hechos

```
Consulta empresarial v2.3.0 (cuenta 7788, 2,4 M transferencias)
  └─ count(*) de 8,2 s + ORDER BY con ordenamiento en disco + OFFSET de hasta 19,4 s    (l.09, l.12, l.24)
       └─ el navegador reintenta a los 5 s sin cancelar; Actualizar suma otra petición   (l.06, l.11, l.14)
            └─ la consulta sigue en la base aunque el cliente se desconecte              (l.13)
                 └─ 19 de 22 consultas activas son el count(*) de la 7788                (l.22)
                      └─ pool r2dbc compartido 10/10 ocupado, 6 en espera                (l.15)
                           └─ el POST de transferencias espera 4,1 s una conexión        (l.17, l.19)
                                └─ el canal se rinde a los 3 s: «Intenta de nuevo»       (l.18)
                                     └─ la persona reenvía con una Idempotency-Key NUEVA (l.20)
                                          └─ dos transferencias registradas             (l.19, l.21, l.29)
```

## 2. Hipótesis descartadas

| # | Hipótesis | Evidencia que la descarta |
|---|---|---|
| H1 | El despliegue de v2.3.0 dañó el registro de transferencias. | l.01: «el registro de transferencias no cambió». El POST no fallaba por lógica: esperaba conexión del pool (l.17) y, cuando llegaba, registraba bien (201 en l.19 y l.21). Se recuperó al apagar solo la consulta, sin revertir el despliegue (l.27 y l.28). |
| H2 | Al servicio le faltaron CPU o memoria, o hubo pausas de GC. | l.16, en pleno incidente: CPU 34 %, memoria JVM 41 %, pausas de GC < 15 ms. El servicio estaba ocioso, esperando a la base. |
| H3 | El pool de conexiones era muy pequeño. | l.26: subirlo de 10 a 30 llevó la CPU de la base al 100 % y la alerta siguió. Más conexiones solo dejaron entrar más consultas costosas a la base. El pool era el síntoma, no la causa. |
| H4 | La base de datos estaba lenta en general. | l.05: a la misma hora, la consulta de la cuenta 1001 (212 transferencias) respondió en 41 ms. Lo lento era una consulta concreta sobre una cuenta con millones de filas. |
| H5 | El error de Angular NG0100 rompió la pantalla y provocó los reintentos. | l.04: `ExpressionChangedAfterItHasBeenCheckedError` es una advertencia de detección de cambios en modo desarrollo. No cancela ni repite peticiones. Los reintentos los explica el timeout de 5 s (l.06 y l.11). |
| H6 | El servidor no respetó la Idempotency-Key y por eso hubo duplicados. | l.20: el canal envió el segundo POST «con Idempotency-Key nueva». Para el servidor eran dos intenciones distintas y registrar ambas era lo correcto. |
| H7 | Fue un pico de tráfico o un abuso. | l.02, l.08 y l.14: son dos usuarios legítimos de la misma empresa (E-5521 y E-6610) y sus reintentos. Bastan unas pocas peticiones de esta consulta para saturar la base. |

## 3. Causa raíz

### Causa principal: diseño de la consulta, en la capa de persistencia

La consulta paginada de v2.3.0 tiene un costo que crece con el tamaño de la cuenta y con la profundidad de la página:

1. **`count(*)` en cada petición** para devolver el total: recorre las 2.413.877 filas de la cuenta y tarda 8.166 ms (l.03 y l.09).
2. **Índice que no sirve para el orden pedido.** `ix_transferencia_cuenta(cuenta_origen_id)` (l.30) filtra por cuenta, pero no ordena por `creada_en`. La base lee 2,4 millones de filas y las ordena en disco (*external merge*, 184 MB, l.12) para devolver solo 50.
3. **`OFFSET` proporcional a la página.** «Última página» pide `OFFSET 2413850` y tarda 19.422 ms (l.23 y l.24).

Con cuentas de personas (unas 180 transferencias) nada de esto se nota. Con cuentas de recaudo empresarial (más de 2,4 millones, y 80.000 más cada mes) cada petición retiene una conexión durante segundos.

### Factores que la amplificaron

| Capa | Factor | Evidencia |
|---|---|---|
| Cliente | Reintento automático de una **consulta** a los 5 s, hasta 3 veces, sin cancelar la petición anterior. | l.02, l.06, l.11 |
| Cliente | «Actualizar» lanza otra petición con las anteriores todavía pendientes. | l.14 |
| Cliente | Botón «Última página», que invita a la consulta más costosa. | l.23 |
| Servicio | Cuando el cliente se desconecta, la consulta SQL sigue ejecutándose. | l.13 |
| Servicio | Un solo pool para consulta y registro: una consulta lenta deja sin conexiones al registro. | l.15, l.17 |
| Servicio | Sin tiempo máximo para obtener una conexión ni para ejecutar una sentencia. | l.17 y l.19 (4.120 ms de espera) |

### Causa de los duplicados: capa cliente

El servidor aplicó bien la idempotencia. El canal falló dos veces: dijo «No pudimos completar la transferencia» cuando en realidad **no sabía** el resultado (l.18), y el reenvío llevó una **clave nueva** (l.20). La Idempotency-Key debe identificar la intención de transferir, no cada clic.

## 4. Corrección

**Inmediata (ya aplicada por operaciones):** apagar la bandera `consulta-empresarial` (l.27).

**Definitiva:**

1. **Paginación por cursor (keyset), sin total.** La página siguiente empieza después de la última `(creada_en, id)` entregada. No hay `count(*)` ni `OFFSET`.
2. **Índice compuesto** `(cuenta_origen_id, creada_en DESC, id DESC)`: la base lee directamente las 50 filas en el orden pedido.
3. **Tiempos máximos** en el servicio: obtener una conexión, ejecutar una sentencia y esperar un bloqueo. Superarlos responde 503 en lugar de retener conexiones.
4. **Cliente:** la consulta no se reintenta sola y no se lanza otra mientras hay una en curso. El registro reintenta con la **misma** clave y cancela la petición anterior. Si se agotan los reintentos, dice que no se sabe si la transferencia se registró y que reenviarla es seguro.
5. **Pools separados** para consulta y registro (bulkhead). Recomendado, no implementado en este corte (ver `RIESGOS.md`, R-02).

## 5. Cómo lo previene este corte

| Falla del incidente | Mecanismo en el corte | Evidencia |
|---|---|---|
| `count(*)` de 8,2 s | La respuesta no trae total: `{cuenta, transferencias, siguienteCursor}`. | `ConsultarTransferencias`, `PaginaTransferenciasResponse` |
| Ordenamiento en disco de 184 MB | Índice `ix_transferencia_cuenta_fecha`. | `EXPLAIN ANALYZE` de una página profunda de la 7788: *Index Only Scan*, 51 filas leídas, **0,65 ms**, sin *Sort* |
| `OFFSET` de 19,4 s | Cursor: cualquier página cuesta lo mismo. | k6 con 105.797 transferencias en la 7788, 20 usuarios y 50 % de páginas profundas al azar: **p95 142 ms**, 0 % de errores (`perf/resultados.txt`) |
| Consultas que retienen conexiones | `statementTimeout` 2 s, `lockTimeout` 1 s, espera máxima de conexión 2 s y 503. | `application.yml`, `ManejadorErrores.noDisponible` |
| El registro espera al pool | Pool de 20 conexiones precalentado; registro de 20 usuarios desde cuentas distintas. | k6: **p95 164 ms**, 0 % de errores |
| Reintentos que se acumulan | El GET no se reintenta solo, tiene timeout de 5 s y no se repite si hay otro en curso. El POST cancela la petición anterior al vencer. | `transferencias.api.ts`; prueba «sin respuesta en 3 s reintenta… y cancela la petición anterior» |
| Clave nueva en el reenvío | Una Idempotency-Key por intención: se reutiliza mientras los datos no cambien. | `FormularioTransferenciaEstado.claveParaEnviar`; prueba «reenviar los mismos datos tras un fallo de red usa la misma Idempotency-Key» |
| Duplicado si llegan dos POST a la vez | Servidor: bloqueo de la cuenta y búsqueda de la clave en la misma transacción, y `UNIQUE (cliente_id, idempotency_key)`. | 10 POST simultáneos con la misma clave registran **una** transferencia (`TransferenciasApiTest`) |
| «Intenta de nuevo» engañoso | El mensaje dice que no se sabe el resultado y que reenviar no cobra dos veces. | `NuevaTransferenciaComponent.alFallar` |

### Lo que este corte todavía no previene

- **Consulta y registro comparten pool.** Los timeouts limitan cuánto tiempo puede retener una conexión una consulta, pero un pool separado sería la garantía completa (R-02).
- **Muchos usuarios transfiriendo a la vez desde la misma cuenta empresarial.** El bloqueo de la fila los atiende en serie: con 20 a la vez sobre la 7788 el p95 sube a 2,01 s y el 6,9 % recibe 503. El reintento es seguro gracias a la idempotencia, pero la experiencia se degrada (R-01).
