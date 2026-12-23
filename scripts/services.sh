#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
. ./scripts/env.sh
mkdir -p .run
if ! nc -z -w 3 "$MYSQL_HOST" "$MYSQL_PORT" 2>/dev/null; then
  if [[ $MYSQL_HOST != 127.0.0.1 || $MYSQL_PORT != 3306 ]]; then
    echo "无法连接 MySQL $MYSQL_HOST:$MYSQL_PORT，请检查 .env 及外部服务。" >&2
    exit 1
  fi
  mysqld=/opt/homebrew/opt/mysql@8.0/bin/mysqld
  if [[ ! -x $mysqld || ! -d /opt/homebrew/var/mysql ]]; then
    echo '请先安装并初始化 Homebrew mysql@8.0，或在本机 3306 端口启动 MySQL 8。' >&2
    exit 1
  fi
  "$mysqld" --datadir=/opt/homebrew/var/mysql --bind-address=127.0.0.1 --daemonize --log-error=/opt/homebrew/var/mysql/mysqld-error.log
fi
if ! nc -z -w 3 "$REDIS_HOST" "$REDIS_PORT" 2>/dev/null; then
  if [[ $REDIS_HOST != 127.0.0.1 || $REDIS_PORT != 6379 || -n $REDIS_PASSWORD ]]; then
    echo "无法连接 Redis $REDIS_HOST:$REDIS_PORT，请先启动已配置的服务。" >&2
    exit 1
  fi
  if ! command -v redis-server >/dev/null; then
    echo '请先安装 redis-server，或在本机 6379 端口启动 Redis。' >&2
    exit 1
  fi
  redis-server --daemonize yes --bind 127.0.0.1 --dir "$PWD/.run" --logfile "$PWD/.run/redis.log" --pidfile "$PWD/.run/redis.pid"
  for ((n=0;n<50;n++)); do
    if nc -z 127.0.0.1 6379 2>/dev/null; then exit 0; fi
    sleep 0.1
  done
  echo 'Redis 启动超时，请查看 .run/redis.log。' >&2
  exit 1
fi
