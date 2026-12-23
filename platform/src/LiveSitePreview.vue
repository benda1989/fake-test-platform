<script setup>
import { ref, onBeforeMount, onMounted, onUnmounted, watch, computed } from 'vue'
import { Monitor, Smartphone, X, Maximize2, Minimize2, ArrowLeftRight, PanelsTopLeft } from 'lucide-vue-next'

import { useFloatingWindow } from './floatingWindow'
const { target, expanded, maximize, restore, checkWindow, focusWindow } = useFloatingWindow(
  'community-site-preview-position',
  '实时预览 · 站点配置',
)
const left = ref(false)
const props = defineProps({ config: Object, focusId: String })
defineEmits(['close'])
const frame = ref()
const viewport = ref()
const guest = ref(true)
const mobile = ref(true)
const width = ref(390)
const height = ref(640)
const nativeWidth = computed(() => (mobile.value ? 390 : 1280))
const scale = computed(() => Math.min(1, Math.max(1, width.value) / nativeWidth.value))
const status = ref('正在加载…')
let timer
function send() {
  clearTimeout(timer)
  const config = JSON.parse(JSON.stringify(props.config))
  frame.value?.contentWindow?.postMessage({ type: 'site-update', config, focusId: props.focusId }, location.origin)
}
function receive(e) {
  if (e.origin !== location.origin || e.source !== frame.value?.contentWindow) return
  if (e.data?.type === 'site-ready') send()
  if (e.data?.type === 'site-rendered') status.value = e.data.error || '实时同步'
}
watch(
  () => [props.config, props.focusId],
  () => {
    status.value = '更新中…'
    clearTimeout(timer)
    timer = setTimeout(send, 90)
  },
  { deep: true },
)
const observer = new ResizeObserver(([entry]) => {
  width.value = entry.contentRect.width
  height.value = entry.contentRect.height
})
// Open on the preview click, before the iframe can load in the small window.
onBeforeMount(maximize)
onMounted(() => {
  observer.observe(viewport.value)
  window.addEventListener('focus', checkWindow)
  window.addEventListener('message', receive)
})
onUnmounted(() => {
  observer.disconnect()
  window.removeEventListener('focus', checkWindow)
  clearTimeout(timer)
  window.removeEventListener('message', receive)
})
</script>
<template>
  <Teleport to=".preview-controls">
    <button type="button" v-if="target" class="outline" @click="focusWindow"><Maximize2 />返回预览窗口</button>
  </Teleport>
  <Teleport :to="target || '.app'">
    <aside
      class="live panel"
      :class="{ expanded, left }"
      aria-label="站点实时预览"
      @keydown.esc="expanded ? restore() : $emit('close')"
    >
      <div class="toolbar">
        <strong><PanelsTopLeft />实时预览</strong>
        <small role="status">{{ status }}</small>
        <button
          type="button"
          v-if="!expanded"
          class="swap"
          @click="left = !left"
          aria-label="切换小窗位置"
          title="切换小窗位置"
        >
          <ArrowLeftRight />
        </button>
        <button type="button" v-if="expanded" @click="restore"><Minimize2 />返回小窗</button>
        <button type="button" v-else @click="maximize" title="在独立窗口中预览"><Maximize2 />最大化</button>
        <button type="button" aria-label="关闭实时预览" @click="$emit('close')"><X /></button>
      </div>
      <div class="toolbar modes">
        <button type="button" v-for="v in [true, false]" :aria-pressed="guest === v" @click="guest = v">
          {{ v ? '访客' : '本人' }}
        </button>
        <button type="button" :aria-pressed="mobile" @click="mobile = true"><Smartphone />手机</button>
        <button type="button" :aria-pressed="!mobile" @click="mobile = false"><Monitor />桌面</button>
      </div>
      <div ref="viewport" class="viewport">
        <iframe
          ref="frame"
          title="实时首页预览"
          :key="String(guest) + expanded"
          tabindex="-1"
          :src="'/?preview=0&live=1&audience=' + (guest ? 'guest' : 'self')"
          :style="{
            width: nativeWidth + 'px',
            height: height / scale + 'px',
            left: Math.max(0, (width - nativeWidth) / 2) + 'px',
            transform: 'scale(' + scale + ')',
          }"
        />
      </div>
    </aside>
  </Teleport>
</template>
<style scoped>
.live {
  --accent: #087c72;
  --soft: #eaf6f5;
  position: fixed;
  right: 24px;
  bottom: 88px;
  width: min(420px, calc(100vw - 32px));
  height: min(70dvh, 730px);
  padding: 12px;
  display: flex;
  flex-direction: column;
  z-index: 9;
  background: white;
  box-shadow: 0 10px 36px #14383530;
  border: 1px solid var(--line);
  border-radius: 18px;
}
.live.left {
  right: auto;
  left: 24px;
}
.live.expanded {
  inset: 0;
  width: 100%;
  height: 100dvh;
  border: 0;
  border-radius: 0;
}
.toolbar,
.toolbar strong {
  display: flex;
  align-items: center;
  gap: 7px;
}
.toolbar {
  flex-wrap: wrap;
  margin-bottom: 10px;
}
.toolbar strong svg {
  color: var(--accent);
}
.toolbar small {
  margin-right: auto;
  max-width: 9em;
  overflow-wrap: anywhere;
}
.toolbar button {
  font-size: 13px;
  padding: 6px;
  border-radius: 7px;
  color: var(--muted);
}
.toolbar button:hover,
.modes [aria-pressed='true'] {
  color: var(--accent);
  background: var(--soft);
}
.modes button {
  flex: 1;
}
.modes [aria-pressed='true'] {
  font-weight: 650;
}
.viewport {
  flex: 1;
  min-height: 0;
  position: relative;
  overflow: hidden;
  border-radius: 12px;
  background: #eff4f5;
  border: 1px solid var(--line);
}
iframe {
  border: none;
  position: absolute;
  top: 0;
  transform-origin: top left;
  max-width: none;
}
@media (max-width: 520px) {
  .live:not(.expanded) {
    bottom: 76px;
    left: 10px;
    right: 10px;
    width: auto;
    height: 44dvh;
    padding: 8px;
  }
  .toolbar {
    margin-bottom: 4px;
    gap: 4px;
  }
  .swap {
    display: none;
  }
}
</style>
