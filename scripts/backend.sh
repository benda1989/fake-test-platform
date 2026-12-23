#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
. ./scripts/env.sh
umask 077
mkdir -p .run
if [[ ! -f .run/datasource.key ]]; then
  node -e "require('node:fs').writeFileSync('.run/datasource.key',require('node:crypto').randomBytes(16).toString('hex'),{flag:'wx',mode:0o600})"
fi
export COMMUNITY_DATASOURCE_KEY="$(cat .run/datasource.key)"
cd jeecg-boot
module=jeecg-module-system/jeecg-system-start
jar=$module/target/jeecg-system-start-3.9.6.jar
if [[ ! -f "$jar" || ! -f "$jar.original" || ${1:-} == build ]] || [[ -n $(find "$module/src/main" -newer "$jar.original" -print -quit) ]]; then
  mvn -pl "$module" -am package -DskipTests
fi
# Spring Boot loads dependencies lazily. Maven may replace the build while
# the demo is serving requests, so keep this process on its own copy.
mkdir -p ../.run
runtime=$(mktemp -d "$PWD/../.run/backend.XXXXXXXX")
cleanup() {
  if [[ -n ${jvm:-} ]]; then
    kill "$jvm" 2>/dev/null || true
    wait "$jvm" 2>/dev/null || true
  fi
  rm -f "$runtime/backend.jar"
  rmdir "$runtime"
}
trap cleanup EXIT
trap 'exit 130' INT TERM
cp "$jar" "$runtime/backend.jar"
"$JAVA_HOME/bin/java" -jar "$runtime/backend.jar" --spring.profiles.active=dev,community &
jvm=$!
wait "$jvm"
unset jvm
