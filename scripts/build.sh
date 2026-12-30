#!/usr/bin/env bash
# 生产构建：后端可执行 jar + PC 管理端 dist + H5 dist
# 用法：./scripts/build.sh            后端执行单元测试之外的全部构建（跳过测试）
#       RUN_TESTS=1 ./scripts/build.sh 先跑验收测试再打包
# 环境变量：MVN_FLAGS（如 -o 离线构建）
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck disable=SC1091
. "$SCRIPT_DIR/_env.sh"

echo "[build] 1/3 构建后端..."
if [ "${RUN_TESTS:-0}" = "1" ]; then
  (cd "$ROOT_DIR/backend" && mvn ${MVN_FLAGS:-} -B package)
else
  (cd "$ROOT_DIR/backend" && mvn ${MVN_FLAGS:-} -B -q -DskipTests package)
fi

install_deps() {
  local dir="$1"
  if [ ! -d "$dir/node_modules" ]; then
    if [ -f "$dir/package-lock.json" ]; then
      (cd "$dir" && npm ci)
    else
      (cd "$dir" && npm install)
    fi
  fi
}

echo "[build] 2/3 构建 PC 管理端..."
install_deps "$ROOT_DIR/web/admin"
(cd "$ROOT_DIR/web/admin" && npm run build)

echo "[build] 3/3 构建 H5 移动端..."
install_deps "$ROOT_DIR/web/h5"
(cd "$ROOT_DIR/web/h5" && npm run build)

echo "[build] 完成："
echo "  - backend/target/storepilot-api.jar"
echo "  - web/admin/dist"
echo "  - web/h5/dist"
