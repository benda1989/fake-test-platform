#!/usr/bin/env bash
# The renderer supplies the reference path and the TTS endpoint.
set -euo pipefail
: "${AVATAR_REFERENCE_AUDIO:?Missing AVATAR_REFERENCE_AUDIO}"
: "${AVATAR_TTS_URL:?Missing AVATAR_TTS_URL}"
ref=$AVATAR_REFERENCE_AUDIO
if [[ ! -f "$ref" || ! -r "$ref" || ! -s "$ref" ]]; then
  echo '请检查参考音频配置及文件权限。' >&2
  exit 1
fi
# Quote the multipart filename so spaces, commas and semicolons stay in the path.
ref=${ref//\\/\\\\}
ref=${ref//\"/\\\"}
exec curl -q --noproxy '*' --proto '=http,https' --fail --silent --show-error \
  --connect-timeout 3 --max-time 90 \
  -F "reference_audio=@\"$ref\";filename=reference.wav;type=audio/wav" -F 'text=<-' \
  -F language=ZH -F emotion_weight=0.65 -F max_text_tokens_per_segment=120 \
  -F interval_silence=200 -F duration_factor=1.0 \
  --url "$AVATAR_TTS_URL"
