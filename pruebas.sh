#!/usr/bin/env bash
# Corre todas las pruebas automatizadas: backend (JUnit + Testcontainers) y frontend (Karma + axe-core).
set -euo pipefail

raiz="$(cd "$(dirname "$0")" && pwd)"

echo "== Backend =="
(cd "$raiz/backend" && ./mvnw -q test)

echo "== Frontend =="
(cd "$raiz/frontend" && { [ -d node_modules ] || npm ci; } && npm run test:ci)

echo "Todas las pruebas pasaron."
