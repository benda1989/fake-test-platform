<script setup>
import { watch, ref } from 'vue'
import { online } from './store'
const props = defineProps({ version: String, alt: { type: String, default: '' } })
const src = ref()
watch(
  [() => props.version, online],
  async ([version, signed], _, cleanup) => {
    src.value = ''
    if (!version) return
    const controller = new AbortController()
    let url
    cleanup(() => {
      controller.abort()
      if (url) URL.revokeObjectURL(url)
    })
    try {
      const r = await fetch('/jeecg-boot/community/' + (signed ? '' : 'public/') + 'image/' + version, {
        headers: signed ? { 'X-Access-Token': sessionStorage.getItem('gg-session') } : {},
        signal: controller.signal,
      })
      if (r.ok) {
        const blob = await r.blob()
        if (!controller.signal.aborted) src.value = url = URL.createObjectURL(blob)
      }
    } catch {}
  },
  { immediate: true },
)
</script>
<template><img v-if="src" :src="src" :alt="alt" class="portrait" @error="src = ''" /><slot v-else /></template>
<style>
.portrait {
  height: 36px;
  width: 36px;
  border-radius: 11px;
  object-fit: cover;
  flex: none;
  vertical-align: middle;
}
.byline .portrait,
.identity .portrait {
  border-radius: 50%;
  width: 29px;
  height: 29px;
}
</style>
