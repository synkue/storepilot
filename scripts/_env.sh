#!/usr/bin/env bash
# 读取项目根目录的 .env.local（优先）或 .env，并导出为环境变量。
# 用法：在其它脚本中 source 本文件，或直接执行 `source scripts/_env.sh`。
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
if [ -f "$ROOT_DIR/.env.local" ]; then
  ENV_FILE="$ROOT_DIR/.env.local"
elif [ -f "$ROOT_DIR/.env" ]; then
  ENV_FILE="$ROOT_DIR/.env"
else
  echo "[storepilot] 未找到 .env.local 或 .env，请先复制 .env.example 并填写配置。" >&2
  return 1 2>/dev/null || exit 1
fi
set -a
# shellcheck disable=SC1090
. "$ENV_FILE"
set +a
export ROOT_DIR
