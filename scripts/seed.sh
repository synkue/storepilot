#!/usr/bin/env bash
# 初始化演示数据：平台管理员 admin + 两个演示租户（demo_a 悦享便利店 / demo_b 鲜果时光）
# 说明：会连接 DATABASE_URL 指向的数据库并执行 Flyway 迁移（如未迁移）；已存在的租户会自动跳过。
# 用法：./scripts/seed.sh
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck disable=SC1091
. "$SCRIPT_DIR/_env.sh"

cd "$ROOT_DIR/backend"
if [ ! -f target/storepilot-api.jar ]; then
  echo "[seed] 未找到后端 jar，先执行构建..."
  mvn ${MVN_FLAGS:-} -B -q -DskipTests package
fi
echo "[seed] 开始初始化演示数据（日志同时写入 .tmp/seed.log）..."
mkdir -p "$ROOT_DIR/.tmp"
# 必须在 backend/ 目录下运行，主配置通过 optional:file:../.env.local 读取环境变量
java -jar target/storepilot-api.jar --storepilot.seed=true --spring.main.web-application-type=none 2>&1 | tee "$ROOT_DIR/.tmp/seed.log"
