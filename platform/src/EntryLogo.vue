<script setup>
import { computed } from 'vue'
import Picture from './Picture.vue'

const props = defineProps({ item: { type: Object, required: true }, kind: { type: String, required: true } })
// Each motif uses a solid silhouette and a smaller contrasting detail.
const themes = {
  help: ['#2569ca', '#78c5ff', '#eaf4ff'],
  book: ['#087d72', '#4ac9a2', '#e0f7ef'],
  talk: ['#6744c4', '#ae8df5', '#f0ebff'],
  idea: ['#b85415', '#ffb834', '#fff2d9'],
  mobile: ['#3764c2', '#44c2cb', '#e9f2ff'],
  chart: ['#086f83', '#47c8ad', '#ddf6f3'],
  tools: ['#6545be', '#f29564', '#f1ecff'],
  focus: ['#b03b60', '#f99084', '#ffebef'],
  papers: ['#286488', '#63b6e3', '#e5f4fa'],
  method: ['#6650bd', '#58beb8', '#f1eeff'],
  dashboard: ['#196fab', '#54c6bb', '#e1f5ff'],
  graph: ['#4553ba', '#40b9bd', '#ecedff'],
  journal: ['#087764', '#edb436', '#e0f5eb'],
  bell: ['#a95618', '#ffb52e', '#fff2d8'],
  test: ['#155ca2', '#41c0b3', '#e7f4ff'],
  note: ['#774db3', '#dd86c0', '#f5eafe'],
  compass: ['#116b80', '#fe945a', '#e3f5fa'],
  scope: ['#445cc0', '#93a7ff', '#edf0ff'],
  team: ['#236f9b', '#59bfbe', '#e5f5fa'],
}
const rules = [
  [/求助|答疑/, 'help'],
  [/经验|分享/, 'book'],
  [/讨论|交流/, 'talk'],
  [/建议|创意/, 'idea'],
  [/巡检/, 'test'],
  [/移动|办公/, 'mobile'],
  [/可视化/, 'chart'],
  [/看板/, 'dashboard'],
  [/工具|效率/, 'tools'],
  [/选题/, 'focus'],
  [/文献|精读/, 'papers'],
  [/实证/, 'method'],
  [/回归|统计/, 'graph'],
  [/荐刊|投稿/, 'compass'],
  [/选刊|期刊/, 'journal'],
  [/消息|通知/, 'bell'],
  [/笔记|原文/, 'note'],
  [/宽题|窄题|测评/, 'scope'],
]
const defaults = {
  categories: ['talk', 'book', 'idea', 'help'],
  products: ['dashboard', 'tools', 'mobile', 'graph'],
  circles: ['team', 'focus', 'tools', 'compass'],
  activities: ['test', 'scope', 'note', 'bell'],
}
const motif = computed(() => {
  const title = props.item.name || props.item.title || ''
  const match = rules.find(([pattern]) => pattern.test(title))
  if (match) return match[1]
  const choices = defaults[props.kind]
  const hash = Array.from(title).reduce((n, ch) => (n * 31 + ch.codePointAt(0)) >>> 0, 0)
  return choices[hash % choices.length]
})
const colors = computed(() => themes[motif.value])
</script>

<template>
  <span class="entry-logo" aria-hidden="true">
    <Picture :version="item.logo">
      <svg
        viewBox="0 0 48 48"
        :style="{ color: colors[0], background: colors[2], '--detail': colors[1] }"
        fill="currentColor"
        stroke-linecap="round"
        stroke-linejoin="round"
      >
        <g v-if="motif === 'help'">
          <path d="M9 23a15 14 0 1 1 9 13l-8 2 2-7q-3-3-3-8" />
          <path class="line highlight" d="M19 19a5 5 0 1 1 8 4l-3 2v1" />
          <circle cx="24" cy="31" r="1.8" class="accent" />
        </g>
        <g v-else-if="motif === 'book'">
          <path d="M8 12q10-2 15 3v23q-6-5-15-3z" />
          <path class="accent" d="M40 12q-10-2-15 3v23q6-5 15-3z" />
          <path class="line highlight" d="m14 19 4 1m-4 5 4 1m12-6 4-1" />
        </g>
        <g v-else-if="motif === 'talk'">
          <path class="accent" d="M19 18h16q5 0 5 5v8q0 4-4 4v5l-7-5H19z" />
          <path d="M8 15q0-5 5-5h14q5 0 5 5v9q0 5-5 5h-8l-7 5v-5q-4 0-4-5z" />
          <path class="line highlight" d="M15 17h10m-10 5h6" />
        </g>
        <g v-else-if="motif === 'idea'">
          <path class="accent" d="M19 32c0-6-7-7-7-14a12 11 0 1 1 24 0c0 7-7 8-7 14z" />
          <path class="line" d="M24 31v-8l-4-4m4 4 4-4m-9 14h10m-8 5h6" />
        </g>
        <g v-else-if="motif === 'mobile'">
          <rect x="11" y="7" width="21" height="34" rx="5" />
          <path class="line highlight" d="M19 12h5m-4 24h3" />
          <path class="accent" d="m16 24 25-10-9 18-5-5-5 4 1-6z" />
          <path class="line highlight" d="m24 25 10-6" />
        </g>
        <g v-else-if="motif === 'chart'">
          <rect x="9" y="25" width="8" height="13" rx="2" />
          <rect class="accent" x="20" y="18" width="8" height="20" rx="2" />
          <rect x="31" y="10" width="8" height="28" rx="2" />
          <path class="line" d="m10 17 8-7h5" />
        </g>
        <g v-else-if="motif === 'tools'">
          <rect x="9" y="10" width="13" height="13" rx="3" />
          <rect x="9" y="26" width="13" height="13" rx="3" />
          <rect x="25" y="26" width="13" height="13" rx="3" />
          <path class="accent" d="m32 6 3 7 7 3-7 3-3 7-3-7-7-3 7-3z" />
        </g>
        <g v-else-if="motif === 'focus'">
          <circle class="line" cx="22" cy="26" r="14" />
          <circle class="line" cx="22" cy="26" r="7" />
          <path class="line" d="m22 26 13-13" />
          <path class="accent" d="m30 18 1-7 7-5v5h5l-6 7z" />
        </g>
        <g v-else-if="motif === 'papers'">
          <rect class="accent" x="9" y="12" width="22" height="28" rx="3" transform="rotate(-10 20 26)" />
          <rect x="16" y="8" width="22" height="29" rx="3" />
          <path class="line highlight" d="M22 16h10m-10 6h10m-10 6h5" />
        </g>
        <g v-else-if="motif === 'method'">
          <path class="line" d="M24 12 12 33h24z" />
          <circle cx="24" cy="12" r="6" />
          <circle cx="12" cy="33" r="6" />
          <circle class="accent" cx="36" cy="33" r="6" />
        </g>
        <g v-else-if="motif === 'dashboard'">
          <rect x="7" y="9" width="34" height="25" rx="4" />
          <path class="line" d="M24 33v5m-6 1h12" />
          <circle class="accent" cx="18" cy="21" r="6" />
          <path class="line highlight" d="M29 18h6m-6 7h3" />
        </g>
        <g v-else-if="motif === 'graph'">
          <path class="line" d="M9 10v28h30M14 31l22-18" />
          <g class="accent">
            <circle cx="16" cy="20" r="3.5" />
            <circle cx="27" cy="29" r="3.5" />
            <circle cx="36" cy="22" r="3.5" />
          </g>
        </g>
        <g v-else-if="motif === 'journal'">
          <rect x="11" y="9" width="26" height="31" rx="4" />
          <path class="line highlight" d="M16 35h16M16 16h6m-6 6h4" />
          <path class="accent" d="M25 7h9v19l-4.5-4-4.5 4z" />
        </g>
        <g v-else-if="motif === 'bell'">
          <circle cx="24" cy="34" r="5" />
          <path class="accent" d="M9 33q5-5 4-12a11 11 0 0 1 22 0q-1 7 4 12z" />
          <path class="line" d="M10 33h28m-14-23V8" />
          <circle cx="35" cy="13" r="5" />
        </g>
        <g v-else-if="motif === 'test'">
          <rect x="10" y="11" width="26" height="29" rx="4" />
          <rect class="accent" x="17" y="7" width="12" height="8" rx="3" />
          <path class="line highlight" d="m17 26 5 5 9-11" />
        </g>
        <g v-else-if="motif === 'note'">
          <rect x="10" y="9" width="23" height="31" rx="4" />
          <path class="line highlight" d="M16 17h10m-10 6h6" />
          <path class="accent" d="m23 29 13-16 6 5-14 16-7 2z" />
        </g>
        <g v-else-if="motif === 'compass'">
          <circle class="line" cx="24" cy="24" r="16" />
          <path class="accent" d="m34 13-5 15-10-8z" />
          <path d="m14 35 5-15 10 8z" />
        </g>
        <g v-else-if="motif === 'scope'">
          <circle class="line" cx="21" cy="21" r="12" />
          <path class="line" style="stroke-width: 5" d="m30 30 9 9" />
          <path class="accent" d="m21 12 3 6 6 3-6 3-3 6-3-6-6-3 6-3z" />
        </g>
        <g v-else>
          <g class="accent">
            <circle cx="31" cy="17" r="6" />
            <path d="M21 36a10 10 0 0 1 20 0z" />
          </g>
          <circle cx="18" cy="18" r="7" />
          <path d="M6 38a12 11 0 0 1 24 0z" />
        </g>
      </svg>
    </Picture>
  </span>
</template>

<style scoped>
.entry-logo {
  display: inline-flex;
  flex: none;
  vertical-align: middle;
  width: var(--logo-size, 44px);
  height: var(--logo-size, 44px);
  overflow: hidden;
  line-height: 0;
}
.entry-logo svg,
.entry-logo :deep(img) {
  width: 100%;
  height: 100%;
  object-fit: cover;
  border-radius: 27%;
}
.line {
  fill: none;
  stroke: currentColor;
  stroke-width: 2.8;
}
.highlight {
  stroke: white;
}
.accent {
  fill: var(--detail);
}
</style>
