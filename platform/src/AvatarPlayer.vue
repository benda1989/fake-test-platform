<script setup>
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { AudioLines, Pause, Play, RotateCcw, Square } from 'lucide-vue-next'

const props = defineProps({ playbackId: String, session: String, waiting: Boolean })
const player = ref()
const state = ref('idle')
const status = {
  idle: '等待回答', loading: '正在合成语音…', buffering: '准备画面…', playing: '正在讲解',
  paused: '已暂停', ready: '点击播放', stopped: '已停止', ended: '讲解完毕',
  error: '暂时无法播报', busy: '数字人忙碌中', expired: '回答已过期',
}
let controller, objectUrl
// A single 320 ms fragment can arrive several seconds ahead of the next TTS batch.
const startupBufferSeconds = 4
const mime = 'video/mp4; codecs="avc1.64001E, mp4a.40.2"'

function dispose() {
  controller?.abort()
  controller = null
  const video = player.value
  if (video && objectUrl) {
    video.pause()
    video.removeAttribute('src')
    video.load()
    URL.revokeObjectURL(objectUrl)
    objectUrl = null
  }
}

function stop(reason = 'stopped') {
  dispose()
  state.value = reason
}

async function play() {
  const current = controller
  try {
    await player.value.play()
  } catch (e) {
    if (current && current === controller) {
      if (e.name === 'NotAllowedError') state.value = 'ready'
      else if (e.name !== 'AbortError') stop('error')
    }
  }
}

function once(target, event, signal) {
  return new Promise((resolve, reject) => {
    const cleanup = () => {
      target.removeEventListener(event, done)
      target.removeEventListener('error', fail)
      signal.removeEventListener('abort', fail)
    }
    const done = () => { cleanup(); resolve() }
    const fail = () => { cleanup(); reject(new Error('媒体流已中断')) }
    target.addEventListener(event, done)
    target.addEventListener('error', fail)
    signal.addEventListener('abort', fail)
    if (signal.aborted) fail()
  })
}

async function start() {
  stop('idle')
  if (!props.playbackId || !props.session) return
  const video = player.value
  const token = sessionStorage.getItem('gg-session')
  if (!video || !token) return
  controller = new AbortController()
  const { signal } = controller
  state.value = 'loading'
  try {
    const request = {
      method: 'POST', cache: 'no-store', signal,
      headers: { 'Content-Type': 'application/json', 'X-Access-Token': token, 'X-Community-Session': props.session },
      body: JSON.stringify({ playbackId: props.playbackId }),
    }
    // On an immediate follow-up the previous stream may still be releasing its GPU slot.
    let response
    for (let attempt = 0; attempt < 5; attempt++) {
      if (signal.aborted) return
      response = await fetch('/jeecg-boot/community/ai/avatar', request)
      if (response.status !== 429 || attempt === 4) break
      await new Promise(resolve => setTimeout(resolve, 800))
    }
    if (signal.aborted) return
    if (!response.ok || !response.headers.get('content-type')?.startsWith('video/mp4')) {
      return stop(response.status === 429 ? 'busy' : [403, 410].includes(response.status) ? 'expired' : 'error')
    }
    // Use the popup's media context after Teleport. Keep authentication on the opener.
    const win = video.ownerDocument.defaultView
    state.value = 'buffering'
    if (!win.MediaSource?.isTypeSupported(mime)) {
      const blob = await response.blob()
      if (signal.aborted) return
      video.src = objectUrl = URL.createObjectURL(blob)
      return play()
    }
    const source = new win.MediaSource()
    const opened = once(source, 'sourceopen', signal)
    video.src = objectUrl = win.URL.createObjectURL(source)
    await opened
    const buffer = source.addSourceBuffer(mime)
    const reader = response.body.getReader()
    let started = false
    while (!signal.aborted) {
      const { value, done } = await reader.read()
      if (signal.aborted) return
      if (done) break
      buffer.appendBuffer(value)
      await once(buffer, 'updateend', signal)
      if (!started && buffer.buffered.length && buffer.buffered.end(0) >= startupBufferSeconds) {
        started = true
        play()
      }
    }
    if (!buffer.buffered.length) throw new Error('没有可播放的片段')
    source.endOfStream()
    // Short replies can finish before reaching the startup threshold.
    if (!started) play()
  } catch {
    if (!signal.aborted) stop('error')
  }
}

function resume() {
  if (!objectUrl) return start()
  if (player.value.ended) player.value.currentTime = 0
  play()
}
onMounted(start)
watch(() => props.playbackId, start)
onBeforeUnmount(dispose)
</script>

<template>
  <div class="avatar-player" aria-label="数字人讲解">
    <div class="avatar-face" :class="{ speaking: state === 'playing' }">
      <video ref="player" playsinline preload="auto" poster="/logo.svg" disablepictureinpicture
        @playing="state = 'playing'" @waiting="state === 'playing' && (state = 'buffering')"
        @ended="state = 'ended'" @error="controller && stop('error')" />
    </div>
    <div class="caption">
      <span aria-live="polite"><AudioLines v-if="state === 'playing'" />{{ waiting ? '正在准备回答…' : status[state] }}</span>
      <small>AI 生成</small>
    </div>
    <div class="play-controls" v-if="playbackId && !waiting">
      <button v-if="state === 'playing'" aria-label="暂停讲解" @click="player.pause(); state = 'paused'"><Pause /></button>
      <button v-else-if="['paused', 'ready'].includes(state)" aria-label="播放讲解" @click="resume"><Play /></button>
      <button v-else-if="['ended','error','stopped','busy'].includes(state)" aria-label="重新讲解" @click="resume"><RotateCcw /></button>
      <button v-if="['loading','buffering','playing','paused','ready'].includes(state)" aria-label="停止讲解" @click="stop()"><Square /></button>
    </div>
  </div>
</template>

<style scoped>
.avatar-player {
  position:absolute; bottom:112px; right:clamp(16px,3vw,54px);
  display:flex; flex-direction:column; align-items:center; gap:12px;
  width:clamp(134px,14vw,180px); color:var(--accent); text-align:center;
}
.avatar-face {
  width:100%; aspect-ratio:1; border:4px solid white; border-radius:50%;
  overflow:hidden; background:var(--soft); box-shadow:0 4px 24px #1535351f;
}
.avatar-face.speaking { outline:2px solid color-mix(in srgb,var(--accent) 65%,white); outline-offset:3px }
video { display:block; width:100%; height:100%; object-fit:cover }
.caption span, .play-controls { display:flex; gap:6px; align-items:center; justify-content:center; font-size:13px; font-weight:600 }
.caption small { display:block; font-size:11px; color:var(--muted); margin-top:3px }
.play-controls button { width:34px; height:34px; border:1px solid var(--line); border-radius:50%; background:white }
.play-controls button:hover { background:var(--soft) }
.play-controls svg { width:15px; height:15px }
@media (max-width: 800px), (max-height: 490px) {
  .avatar-player { position:static; flex-direction:row-reverse; flex:none; align-self:flex-end;
    padding:8px 22px 8px 12px; width:auto; text-align:right; gap:13px }
  .avatar-face { width:clamp(60px,17vw,82px); border-width:2px }
  .caption span { justify-content:flex-end }
}
@media (max-height: 490px) {
  .avatar-face { width:48px }
}
</style>
