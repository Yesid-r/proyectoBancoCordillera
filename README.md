# Banco Cordillera — Transferencias a otras cuentas

Corte vertical de la transferencia a otras cuentas: servicio reactivo (Spring Boot 3 + WebFlux + R2DBC), persistencia en PostgreSQL y pantalla en Angular.

## Estructura

| Carpeta | Contenido |
|---|---|
| `backend/` | Servicio Spring Boot 3.5 (Java 17+, WebFlux, R2DBC) |
| `frontend/` | Aplicación Angular 19 |
| `docker-compose.yml` | PostgreSQL 16 para ejecutar el servicio localmente |

## Requisitos

- Java 17 o superior
- Node 20.11 o superior
- Docker con Docker Compose (la base de datos y las pruebas lo usan)

No hace falta instalar Maven: el backend trae Maven Wrapper (`mvnw`).

## Backend

### Ejecutar

```bash
docker compose up -d          # PostgreSQL en localhost:5433
cd backend
./mvnw spring-boot:run        # servicio en http://localhost:8080
```

Al iniciar, el servicio crea las tablas y carga las 4 cuentas de ejemplo si no existen.

### Probar

```bash
cd backend
./mvnw test
```

Corre las pruebas unitarias del dominio y las de integración del contrato HTTP contra un PostgreSQL que Testcontainers levanta y destruye solo (no necesita el `docker compose`).

### API

Todas las peticiones requieren el encabezado `X-Cliente-Id` (lo pone el API gateway).

**Registrar** `POST /api/v1/cuentas/{cuentaId}/transferencias`

```bash
curl -i -X POST http://localhost:8080/api/v1/cuentas/1002/transferencias \
  -H "X-Cliente-Id: P-1001" \
  -H "Idempotency-Key: 7d0c1f9e-6b1a-4a51-9d2e-0b5e3c1a2f10" \
  -H "Content-Type: application/json" \
  -d '{"cuentaDestino":"7012345678","bancoDestino":"0013","monto":250000,"descripcion":"Arriendo diciembre"}'
```

| Respuesta | Cuándo |
|---|---|
| 201 | Transferencia registrada. Si la Idempotency-Key ya se usó con el mismo cuerpo, devuelve la original con `Idempotent-Replayed: true` |
| 400 | Datos o encabezados inválidos; trae `errores: [{campo, mensaje}]` |
| 404 | La cuenta no existe o no es del cliente |
| 409 | La Idempotency-Key ya se usó con otro cuerpo |
| 422 | Regla de negocio: `codigo` SALDO_INSUFICIENTE, LIMITE_DIARIO_EXCEDIDO o MISMA_CUENTA |
| 503 | La base no respondió a tiempo; reintentar con la misma Idempotency-Key |

**Consultar** `GET /api/v1/cuentas/{cuentaId}/transferencias?tamano=20&cursor=...`

- `tamano`: 1 a 50 (por defecto 20).
- `cursor`: el `siguienteCursor` de la respuesta anterior; se omite para la primera página.

```json
{
  "cuenta": { "id": 1002, "numero": "XXXX1002", "saldoDisponible": 749000, "exentaGmf": false },
  "transferencias": [ { "id": "…", "cuentaOrigen": "XXXX1002", "cuentaDestino": "XXXX5678", "…": "…" } ],
  "siguienteCursor": "MTc2NTMy…"
}
```

`siguienteCursor` es `null` cuando no hay más transferencias.

## Frontend

### Instalar y ejecutar

Con el backend corriendo (ver arriba):

```bash
cd frontend
npm ci
npm start                     # http://localhost:4200
```

El servidor de desarrollo redirige `/api` al backend (`proxy.conf.json`), así que no hace falta CORS. La sesión es la de la cliente P-1001 y la pantalla muestra su cuenta 1002.

### Probar

```bash
cd frontend
npm run test:ci
```

Corre las pruebas en Chrome headless, incluida la revisión automática de accesibilidad WCAG 2.2 AA con axe-core. Requiere Google Chrome instalado (o la variable `CHROME_BIN` apuntando a un Chrome o Chromium).

## Todas las pruebas con un solo comando

```bash
./pruebas.sh
```

Corre las pruebas del backend y luego las del frontend; termina con error si alguna falla. En Windows se ejecuta desde Git Bash.
