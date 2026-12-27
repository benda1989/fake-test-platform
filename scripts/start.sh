#!/usr/bin/env bash
# Ctrl+C stops Vue and Jeecg, leaving the shared databases alone.
set -euo pipefail
cd "$(dirname "$0")/.."

usage() {
  echo '用法：./start.sh [build | --check | --reuse-backend | --help]'
  echo '  默认检查环境并启动，build 强制编译后端，--check 仅检查当前环境。'
  echo '  --reuse-backend 复用当前配置的社区后端，跳过编译和数据库升级。'
}
fail() { echo "错误：$*" >&2; exit 1; }
api_ready() {
  # Exercise the compressed response used by browsers, including through Vite.
  curl --noproxy "*" -fsS --compressed --max-time 4 "http://$1:$2/jeecg-boot/community/public" 2>/dev/null |
    grep '"categories"' >/dev/null
}
mode=${1:-}
if (( $# > 1 )); then usage >&2; exit 2; fi
case "$mode" in
  ''|build|--check|--reuse-backend) ;;
  -h|--help) usage; exit 0 ;;
  *) usage >&2; exit 2 ;;
esac

echo '检查本机启动环境…'
. ./scripts/env.sh
for cmd in node pnpm npm mvn mysql redis-cli curl nc grep; do
  command -v "$cmd" >/dev/null || fail "缺少 ${cmd}，请安装并加入 PATH。"
done
jdk=$("$JAVA_HOME/bin/javac" -version 2>&1) || fail '找不到 JDK，请将 JAVA_HOME 指向 JDK 17。'
[[ -x "$JAVA_HOME/bin/java" && $jdk == "javac 17."* ]] || fail "需要 JDK 17，当前为 ${jdk}，请检查 JAVA_HOME。"
# MCP requires Node 22+, Vite 8 requires at least 22.12 on this branch.
node_version=$(node -p 'process.versions.node') || fail '无法运行 Node.js。'
IFS=. read -r major minor _ <<< "$node_version"
(( major > 22 || (major == 22 && minor >= 12) )) || fail "需要 Node.js >= 22.12.0，当前为 ${node_version}。"
for cmd in mvn pnpm npm; do
  "$cmd" --version >/dev/null || fail "$cmd 无法运行，请检查安装和版本。"
done
echo "${jdk}，Node.js ${node_version}，构建工具可用。"

migrations=(scripts/{mcp,rich,files,iteration-01,iteration-02,iteration-03-05,activity-plan,signup-removal,iteration-06,iteration-07}.sql)
for file in platform/{package.json,pnpm-lock.yaml} community-mcp/{package.json,package-lock.json,index.mjs,catalog.json,transport.mjs} \
            jeecg-boot/pom.xml docs/assistant-guide.md "${migrations[@]}"; do
  [[ -r "$file" ]] || fail "缺少或无法读取 ${file}。"
done
[[ -x scripts/services.sh && -x scripts/backend.sh ]] || fail '请检查 scripts/services.sh 和 scripts/backend.sh 的执行权限。'
if [[ -e .run ]]; then
  [[ -d .run && -w .run ]] || fail '请检查 .run 目录的写入权限。'
else
  [[ -w . ]] || fail '项目目录不可写，无法创建 .run。'
fi

for side in api web; do
  host=$API_CONNECT; port=$API_PORT
  if [[ $side == web ]]; then host=$WEB_CONNECT; port=$WEB_PORT; fi
  if [[ $side == api && $mode == --reuse-backend ]]; then
    api_ready "$host" "$port" || fail "$host:$port 上没有可用的社区后端。"
    continue
  fi
  if nc -z "$host" "$port" 2>/dev/null; then
    [[ $mode == --check ]] || fail "$host:$port 已占用，请检查服务或调整 .env。"
    api_ready "$host" "$port" || fail "$host:$port 已占用，但社区接口未正常响应。"
    if [[ $side == web ]]; then
      curl --noproxy '*' -fsS --max-time 4 "http://$host:$port/" | grep '产品共创社区' >/dev/null ||
        fail '前端首页未正常响应。'
    fi
    echo "$host:$port 已运行，社区接口正常。"
  else
    echo "$host:$port 空闲。"
  fi
done
if [[ $mode != --check ]]; then ./scripts/services.sh; fi

mysql_version=$(mysql_local -Nse 'SELECT VERSION()') || fail "请检查 MySQL $MYSQL_HOST:$MYSQL_PORT 和登录配置。"
[[ $mysql_version == 8.* ]] || fail "需要 MySQL 8，当前为 $mysql_version。"
mysql_local "$MYSQL_DATABASE" -e 'SELECT 1 FROM community_category LIMIT 1' >/dev/null ||
  fail "请检查 $MYSQL_DATABASE 库和表。仅在首次建库时执行 ./scripts/init.sh。"
[[ $(mysql_local -Nse 'SELECT @@global.read_only') == 0 ]] || fail 'MySQL 处于只读状态。'
[[ $(redis_local SELECT "$REDIS_DB" 2>&1) == OK ]] || fail "无法选择 Redis $REDIS_HOST:$REDIS_PORT 的 $REDIS_DB 号库。"
[[ $(redis_local -n "$REDIS_DB" PING) == PONG ]] || fail 'Redis 未就绪。'
redis_local INFO persistence | grep '^rdb_last_bgsave_status:ok' >/dev/null ||
  fail 'Redis 快照状态异常，请检查服务及持久化配置。'
echo "MySQL $mysql_version 数据库 $MYSQL_DATABASE 和 Redis $REDIS_DB 号库可用。"

if [[ $COMMUNITY_ASSISTANT_ENABLED == true ]]; then
  echo '已读取 AI助理配置，实际调用请在前台验证。'
fi
if [[ $mode == --check ]]; then
  echo '环境检查通过。'
  exit 0
fi

if [[ ! -x platform/node_modules/.bin/vite || ! -d platform/node_modules/@tiptap/vue-3 || ! -d platform/node_modules/dompurify ]]; then
  env -u COMMUNITY_AVATAR_HOST pnpm --dir platform install --frozen-lockfile
fi
export COMMUNITY_MCP_DIR="$PWD/community-mcp"
if [[ ! -d community-mcp/node_modules/@modelcontextprotocol/sdk ]]; then
  env -u COMMUNITY_AVATAR_HOST npm --prefix community-mcp ci --ignore-scripts --no-audit --no-fund
fi
# Upgrade existing installations without replaying the sample data.
if [[ $mode != --reuse-backend ]]; then
  for file in "${migrations[@]}"; do
    if [[ $file == scripts/iteration-03-05.sql ]]; then
      bootstrap=${COMMUNITY_BOOTSTRAP_ADMIN:-admin_01}
      [[ $bootstrap =~ ^[a-zA-Z][a-zA-Z0-9_.-]{2,47}$ ]] || fail "社区初始管理员账号格式错误"
      mysql_local --init-command="SET @community_admin='$bootstrap'" "$MYSQL_DATABASE" < "$file" >/dev/null || fail "社区权限升级失败。"
      [[ $(mysql_local -N "$MYSQL_DATABASE" -e "SELECT COUNT(*) FROM community_revision WHERE area='access'") == 1 ]] || fail "请指定已有工作人员账号 COMMUNITY_BOOTSTRAP_ADMIN。"
    else
      mysql_local "$MYSQL_DATABASE" < "$file" >/dev/null || fail "执行 $file 失败。"
    fi
  done
fi

server=
cleanup() {
  for pid in ${server:-}; do kill "$pid" 2>/dev/null || true; done
}
trap cleanup EXIT
trap 'exit 130' INT TERM
if [[ $mode == --reuse-backend ]]; then
  echo "已复用 $API_CONNECT:$API_PORT 上的社区后端。"
else
  log=.run/jeecg.log
  if [[ $API_PORT != 8086 ]]; then log=".run/jeecg-$API_PORT.log"; fi
  echo "正在启动后端，日志见 $log …"
  ./scripts/backend.sh "$mode" >"$log" 2>&1 &
  server=$!
  for ((n=0;n<START_TIMEOUT;n++)); do
    kill -0 "$server" 2>/dev/null || break
    if api_ready "$API_CONNECT" "$API_PORT"; then break; fi
    sleep 1
  done
  if ! kill -0 "$server" 2>/dev/null || (( n == START_TIMEOUT )); then
    tail -35 "$log" >&2
    fail '后端启动失败或超时，请查看 .run/jeecg.log。'
  fi
fi
echo "前台 http://$WEB_CONNECT:$WEB_PORT/  后台 http://$WEB_CONNECT:$WEB_PORT/admin"
# Do not pass credentials to the browser build or its development server.
unset COMMUNITY_AVATAR_HOST COMMUNITY_SIGNING_SECRET MYSQL_PWD REDIS_PASSWORD MODEL_KEY SPRING_MAIL_PASSWORD REDISCLI_AUTH MODEL_URL
if [[ "$WEB_HOST" == 127.0.0.1 && $WEB_MODE == auto ]]; then
  pnpm --dir platform dev
else
  pnpm --dir platform build
  node scripts/review.mjs
fi
