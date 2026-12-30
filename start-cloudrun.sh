#!/usr/bin/env bash
set -euo pipefail
APP_ROOT="$(cd "$(dirname "$0")" && pwd)"
export PATH="${APP_ROOT}/bin:${PATH}"
exec "${APP_ROOT}/docker-entrypoint.sh"
