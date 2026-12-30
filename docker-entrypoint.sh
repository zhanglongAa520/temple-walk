#!/usr/bin/env bash
# 单容器入口脚本：先启动本机 Java 后端并等待健康检查就绪，再启动 Node 前端监听 $PORT。
set -euo pipefail

APP_ROOT="${APP_ROOT:-$(cd "$(dirname "$0")" && pwd)}"
cd "$APP_ROOT"

export PORT="${PORT:-8080}"
export HOST="${HOST:-0.0.0.0}"
export BACKEND_HOST="127.0.0.1"
if [ -z "${BACKEND_PORT:-}" ]; then
  if [ "$PORT" = "8081" ]; then
    export BACKEND_PORT="8082"
  else
    export BACKEND_PORT="8081"
  fi
fi
export BACKEND_URL="http://${BACKEND_HOST}:${BACKEND_PORT}"
export XUNLI_DATA_DIR="${XUNLI_DATA_DIR:-${APP_ROOT}/data/web}"
export XUNLI_ZONE="${XUNLI_ZONE:-Asia/Shanghai}"
export FRONTEND_ORIGINS="${FRONTEND_ORIGINS:-auto}"
export COOKIE_SECURE="${COOKIE_SECURE:-true}"

mkdir -p "$XUNLI_DATA_DIR"

backend_pid=""
frontend_pid=""

# 统一优雅关闭前后端子进程
cleanup() {
  trap - EXIT INT TERM
  if [ -n "$frontend_pid" ]; then kill "$frontend_pid" 2>/dev/null || true; fi
  if [ -n "$backend_pid" ]; then kill "$backend_pid" 2>/dev/null || true; fi
  wait 2>/dev/null || true
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

java -Djava.awt.headless=true -cp "out:lib/*" com.yunshang.xunli.Main &
backend_pid=$!

# 等待本机后端健康检查就绪，避免冷启动首请求返回 502
ready=0
for _ in $(seq 1 150); do
  if ! kill -0 "$backend_pid" 2>/dev/null; then
    echo "云上巡礼后端启动失败，正在退出。" >&2
    exit 1
  fi
  if node -e "fetch('http://127.0.0.1:' + process.env.BACKEND_PORT + '/api/health').then(r => process.exit(r.ok ? 0 : 1)).catch(() => process.exit(1))" 2>/dev/null; then
    ready=1
    break
  fi
  sleep 0.2
done

if [ "$ready" -ne 1 ]; then
  echo "等待云上巡礼后端就绪超时。" >&2
  exit 1
fi

node frontend/dev-server.mjs &
frontend_pid=$!

# 监控双进程存活，任一退出即结束容器以便平台自动拉起
while kill -0 "$backend_pid" 2>/dev/null && kill -0 "$frontend_pid" 2>/dev/null; do
  sleep 1
done

echo "检测到一个服务进程已退出，正在关闭容器。" >&2
exit 1
