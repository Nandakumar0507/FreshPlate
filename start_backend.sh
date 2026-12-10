#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

cd "$ROOT/backend"

exec "$ROOT/.venv/bin/uvicorn" \
    whatsapp_api:app \
    --env-file "$ROOT/baileys/.env" \
    --host 127.0.0.1 \
    --port 8765 \
    --no-access-log
