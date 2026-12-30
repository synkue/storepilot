#!/usr/bin/env bash
# 本地开发一键启动：后端(3000) + PC 管理端(5173) + H5 移动端(5174)
# 用法：./scripts/dev.sh            （先构建后端 jar 再启动）
#       ./scripts/dev.sh --no-build （直接使用已有 jar 启动）
# 环境变量：MVN_FLAGS（如 -o 离线）、SKIP_ADMIN=1、SKIP_H5=1 可跳过对应前端
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck disable=SC1091
. "$SCRIPT_DIR/_env.sh"

if ! command -v java >/dev/null 2>&1; then
  echo "[dev] 未找到 java，请安装 JDK 21 并配置 JAVA_HOME/PATH" >&2
  exit 1
fi
if ! command -v node >/dev/null 2>&1; then
  echo "[dev] 未找到 node，请安装 Node.js 20+" >&2
  exit 1
fi

BUILD=1
[ "${1:-}" = "--no-build" ] && BUILD=0

LOG_DIR="$ROOT_DIR/.tmp"
mkdir -p "$LOG_DIR"

PIDS=()
cleanup() {
  echo
  echo "[dev] 正在停止子进程..."
  for pid in "${PIDS[@]:-}"; do
    kill "$pid" 2>/dev/null || true
  done
}
trap cleanup EXIT INT TERM

if [ "$BUILD" = "1" ]; then
  echo "[dev] 构建后端 jar..."
  (cd "$ROOT_DIR/backend" && mvn ${MVN_FLAGS:-} -q -DskipTests package)
fi
if [ ! -f "$ROOT_DIR/backend/target/storepilot-api.jar" ]; then
  echo "[dev] 缺少 backend/target/storepilot-api.jar，请先执行 ./scripts/build.sh 或去掉 --no-build" >&2
  exit 1
fi

echo "[dev] 启动后端 http://localhost:${APP_PORT:-3000}（日志：.tmp/dev-backend.log）"
(cd "$ROOT_DIR/backend" && exec java -jar target/storepilot-api.jar > "$LOG_DIR/dev-backend.log" 2>&1) &
PIDS+=($!)

# 仅开发服务器进程注入演示密码，供登录页“一键填充演示账号”使用（不进入源码与生产构建产物）
if [ -n "${SEED_DEMO_PASSWORD:-}" ]; then
  export VITE_DEMO_PASSWORD="$SEED_DEMO_PASSWORD"
fi

if [ "${SKIP_ADMIN:-0}" != "1" ]; then
  if [ ! -d "$ROOT_DIR/web/admin/node_modules" ]; then
    echo "[dev] 安装 PC 管理端依赖（npm ci）..."
    (cd "$ROOT_DIR/web/admin" && npm ci)
  fi
  echo "[dev] 启动 PC 管理端 http://localhost:5173（日志：.tmp/dev-admin.log）"
  (cd "$ROOT_DIR/web/admin" && exec npm run dev -- --host 127.0.0.1 --port 5173 --strictPort > "$LOG_DIR/dev-admin.log" 2>&1) &
  PIDS+=($!)
fi

if [ "${SKIP_H5:-0}" != "1" ]; then
  if [ ! -d "$ROOT_DIR/web/h5/node_modules" ]; then
    echo "[dev] 安装 H5 依赖（npm install）..."
    (cd "$ROOT_DIR/web/h5" && npm install)
  fi
  echo "[dev] 启动 H5 移动端 http://localhost:5174（日志：.tmp/dev-h5.log）"
  (cd "$ROOT_DIR/web/h5" && exec npm run dev -- --host 127.0.0.1 --port 5174 --strictPort > "$LOG_DIR/dev-h5.log" 2>&1) &
  PIDS+=($!)
fi

echo "[dev] 已启动，按 Ctrl+C 停止全部服务。"
wait
