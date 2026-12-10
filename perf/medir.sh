#!/usr/bin/env bash
# Mide el rendimiento del API con k6 (en Docker) contra el servicio local.
# Requisitos: docker compose up -d y el backend corriendo en localhost:8080.
set -euo pipefail

raiz="$(cd "$(dirname "$0")/.." && pwd)"
psql() { docker exec -i cordillera-postgres psql -U cordillera -d cordillera -v ON_ERROR_STOP=1 "$@"; }

echo "== Cargando 100.000 transferencias en la cuenta 7788 (si faltan) =="
psql < "$raiz/perf/semilla-7788.sql"
psql -tAc "SELECT 'transferencias de la cuenta 7788: ' || count(*) FROM transferencia WHERE cuenta_origen_id = 7788"

# El escenario de registro hace ~3.000 transferencias de 1.000 pesos: se reinicia el
# acumulado del día para que el límite diario (5.000.000) no convierta el POST en 422.
psql -qc "UPDATE cuenta SET acumulado_dia = 0, saldo = 184300000 WHERE id = 7788 OR id BETWEEN 9001 AND 9020"

echo "== k6: 20 usuarios concurrentes por escenario =="
MSYS_NO_PATHCONV=1 docker run --rm -i \
  -e BASE_URL="${BASE_URL:-http://host.docker.internal:8080}" \
  grafana/k6:0.54.0 run --quiet - < "$raiz/perf/carga.js" | tee "$raiz/perf/resultados.txt"
