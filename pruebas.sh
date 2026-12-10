#!/usr/bin/env bash
set -euo pipefail

raiz="$(cd "$(dirname "$0")" && pwd)"

echo "== Backend =="
(cd "$raiz/backend" && ./mvnw -q test)

echo "== Frontend =="
(cd "$raiz/frontend" && { [ -d node_modules ] || npm ci; } && npm run test:ci)

echo "Todas las pruebas pasaron."
