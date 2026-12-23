<script setup>
import { ref, computed, watch, watchEffect } from 'vue'
import { sitePreview, request } from './store'
const props = defineProps({ banners: Array, options: Object })
const emit = defineEmits(['visit'])
const current = ref(0)
const active = computed(() => props.banners[current.value] || props.banners[0])
const url = ref('')
const paused = ref(false)
watchEffect((cleanup) => {
  const delay = Number(props.options?.interval)
  if (!delay || paused.value || props.banners.length < 2 || matchMedia('(prefers-reduced-motion: reduce)').matches)
    return
  const timer = setInterval(() => {
    current.value = (current.value + 1) % props.banners.length
  }, delay * 1000)
  cleanup(() => clearInterval(timer))
})
watch(
  () => active.value.image,
  async (id, _, cleanup) => {
    let cancelled = false
    cleanup(() => (cancelled = true))
    const src = sitePreview
      ? (await request('community/site/image/' + id)).url
      : '/jeecg-boot/community/public/banner/' + id
    if (!cancelled) url.value = src
  },
  { immediate: true },
)
function open(e) {
  if (!active.value.href?.startsWith('https://')) {
    e.preventDefault()
    emit('visit', active.value.href)
  }
}
</script>
<template>
  <section
    class="site-banner"
    :class="{ contain: options?.fit === 'contain' }"
    @mouseenter="paused = true"
    @mouseleave="paused = false"
    @focusin="paused = true"
    @focusout="paused = false"
    aria-label="首页横幅"
  >
    <a v-if="active.href" :href="active.href" @click="open" target="_blank" rel="noopener noreferrer"
      ><img :src="url" :alt="active.alt"
    /></a>
    <img v-else :src="url" :alt="active.alt" />
    <div v-if="banners.length > 1">
      <button
        v-for="(item, i) in banners"
        :aria-label="'第 ' + (i + 1) + ' 张横幅'"
        :aria-pressed="item === active"
        @click="current = i"
      >
        {{ i + 1 }}
      </button>
    </div>
  </section>
</template>
<style scoped>
a {
  display: block;
}
.contain img {
  object-fit: contain;
}
.site-banner {
  position: relative;
  overflow: hidden;
  border-radius: 16px;
  background: var(--soft);
}
img {
  display: block;
  width: 100%;
  height: clamp(165px, 25cqw, 380px);
  object-fit: cover;
}
.site-banner div {
  position: absolute;
  bottom: 10px;
  right: 12px;
  display: flex;
  gap: 7px;
}
button {
  border-radius: 50%;
  background: #13252dcc;
  color: white;
  width: 32px;
  height: 32px;
}
button[aria-pressed='true'] {
  background: white;
  color: #163635;
}
@container (max-width: 480px) {
  .site-banner div {
    bottom: 6px;
    right: 6px;
    gap: 4px;
  }
  button {
    width: 26px;
    height: 26px;
    font-size: 12px;
  }
}
</style>
