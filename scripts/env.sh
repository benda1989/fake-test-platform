# Source from any project entry point. A literal read preserves $, quotes and spaces.
CONFIG_READY=0
while IFS= read -r config_pair; do
  export "$config_pair"
done < <(node "$(dirname "${BASH_SOURCE[0]}")/config.mjs" --export)
[[ $CONFIG_READY == 1 ]] || exit 1
unset config_pair CONFIG_READY
export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home}"
export COMMUNITY_BACKEND="http://$API_CONNECT:$API_PORT"
mysql_local() {
  mysql --protocol=TCP --connect-timeout=5 --default-character-set=utf8mb4 \
    --host="$MYSQL_HOST" --port="$MYSQL_PORT" --user="$MYSQL_USER" "$@"
}
redis_local() {
  if [[ -n $REDIS_PASSWORD ]]; then export REDISCLI_AUTH="$REDIS_PASSWORD"; else unset REDISCLI_AUTH; fi
  redis-cli --raw -h "$REDIS_HOST" -p "$REDIS_PORT" "$@"
}
export COMMUNITY_SIGNING_SECRET="${COMMUNITY_SIGNING_SECRET:-$(node -p "require('node:crypto').randomBytes(16).toString('hex')")}"
