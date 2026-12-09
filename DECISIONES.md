# Registro de decisiones — DS-FS-20261209-ybrf
Inicio: 2026-12-09 19:00 (America/Bogota) · Fin de la Parte 1: <pendiente> · Fin: <pendiente>

## Supuestos
| # | Supuesto | Por qué lo asumí | Qué cambiaría si es falso |
|---|---|---|---|
| S-01 | El "día" del límite diario se calcula en la zona horaria America/Bogota. | El banco es colombiano y el cliente percibe el día en hora local. | Habría que parametrizar la zona y recalcular el acumulado con la nueva frontera del día. |

## Decisiones

### D-01 PostgreSQL en contenedor Docker como base de datos
- **Tema:** stack
- **Contexto:** El enunciado permite H2 en memoria o PostgreSQL en contenedor. El incidente del 2 de diciembre es un problema de planes de consulta, índices y concurrencia.
- **Alternativas consideradas:**
  - H2 en memoria: cero instalación, pero su planificador, sus bloqueos y su rendimiento no representan producción; las mediciones de p95 serían poco creíbles.
  - PostgreSQL en Docker: requiere Docker, pero el comportamiento de índices, `SELECT … FOR UPDATE` y `EXPLAIN` es el mismo que en un entorno real.
- **Decisión:** PostgreSQL en Docker (docker compose).
- **Por qué:** Las verificaciones de rendimiento (p95 ≤ 300 ms con 100.000 transferencias) y de concurrencia (saldo nunca negativo) solo son significativas en el motor real.
- **Consecuencias y trade-offs:** Quien ejecute la prueba necesita Docker. Las pruebas automatizadas también lo necesitarán.
- **Dónde se ve:** `docker-compose.yml`.

## Lo que dejé fuera y por qué

## Si tuviera más tiempo
