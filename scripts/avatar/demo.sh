#!/usr/bin/env bash
# Exercise the same SSH and streaming path as the web backend with synthetic text.
set -euo pipefail
umask 077
cd "$(dirname "$0")/../.."
host=$(node --input-type=module -e "import {config} from './scripts/config.mjs'; process.stdout.write(config().COMMUNITY_AVATAR_HOST)")
if [[ -z $host ]]; then
  echo '请先设置 COMMUNITY_AVATAR_HOST。' >&2
  exit 1
fi
mkdir -p .run
work=$(mktemp -d "$PWD/.run/avatar.XXXXXXXX")
trap 'rm -rf "$work"' EXIT
printf '%s' '打开我的问题与建议，选择待我补充。核对反馈编号，补充浏览器版本，再点击发送跟进。' |
  ssh -T -o BatchMode=yes -o StrictHostKeyChecking=yes -o ConnectTimeout=6 "$host" \
  'exec curl -q --silent --fail --no-buffer --max-time 180 --unix-socket "$HOME/community-avatar/avatar.sock" -H "Content-Type: text/plain" --data-binary @- http://localhost/speak' > "$work/stream.mp4"
ffmpeg -v error -xerror -i "$work/stream.mp4" -map 0:v -map 0:a -f null -
ffmpeg -v error -i "$work/stream.mp4" -c copy -movflags +faststart "$work/demo.mp4"
mv "$work/demo.mp4" .run/avatar-demo.mp4
echo '已验证音视频并生成 .run/avatar-demo.mp4'
