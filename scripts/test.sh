#!/usr/bin/env bash
# 运行后端自动化验收测试（12 个核心场景，详见 backend/src/test/java/com/storepilot/AcceptanceTest.java）
# 安全约束：测试库必须独立且库名以 _test 结尾（默认 storepilot_test），测试启动时会清空并重建该库。
# 用法：./scripts/test.sh [maven 额外参数，如 -Dtest=AcceptanceTest]
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck disable=SC1091
. "$SCRIPT_DIR/_env.sh"

DB_URL="${TEST_DATABASE_URL:-postgresql://postgres:postgres@localhost:5432/storepilot_test}"
DB_NAME_PART="${DB_URL%%\?*}"
DB_NAME_PART="${DB_NAME_PART##*/}"
if [ "${DB_NAME_PART%_test}" = "$DB_NAME_PART" ]; then
  echo "[test] 拒绝执行：TEST_DATABASE_URL 指向的数据库 [$DB_NAME_PART] 不是以 _test 结尾的专用测试库" >&2
  exit 1
fi

export TEST_DATABASE_URL="$DB_URL"
echo "[test] 使用测试库：$DB_NAME_PART"
echo "[test] 测试启动时会清空并重建该库（Flyway V1..V11），请勿指向开发库/生产库。"
cd "$ROOT_DIR/backend"
exec mvn ${MVN_FLAGS:-} -B test "$@"
