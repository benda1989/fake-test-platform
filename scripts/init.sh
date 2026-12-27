#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
. ./scripts/env.sh
[[ ${1:-} == "" || ${1:-} == --demo ]] || { echo "用法：./scripts/init.sh [--demo]" >&2; exit 2; }
umask 077
mkdir -p .run
private_dir=$(mktemp -d "$PWD/.run/init.XXXXXXXX")
trap 'rm -rf "$private_dir"' EXIT
"$JAVA_HOME/bin/javac" -encoding UTF-8 -d "$private_dir" scripts/InitDemo.java \
  jeecg-boot/jeecg-boot-base-core/src/main/java/org/jeecg/common/util/PasswordUtil.java
mysql_local -e "CREATE DATABASE \`$MYSQL_DATABASE\` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci"
mysql_local "$MYSQL_DATABASE" < database/schema.sql
mysql_local "$MYSQL_DATABASE" < database/data.sql
credentials=".run/accounts-$MYSQL_DATABASE-$(basename "$private_dir").tsv"
"$JAVA_HOME/bin/java" -cp "$private_dir" InitDemo "$credentials" | mysql_local "$MYSQL_DATABASE"
echo "四个账号的随机密码仅保存在 ${credentials}，请妥善保管。"
mysql_local "$MYSQL_DATABASE" -e "SELECT (SELECT COUNT(*) FROM community_post) AS posts,(SELECT COUNT(*) FROM community_test_activity) AS activities,(SELECT COUNT(*) FROM community_signup) AS signups,(SELECT COUNT(*) FROM community_issue) AS feedback;"
