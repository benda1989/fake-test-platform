<script setup>
import { ref, watch } from 'vue'
import { loadImage } from './components/editor/files'

const props = defineProps({ html: String })
const photo = ref()
watch([photo, () => props.html], ([node, html], _, cleanup) => {
  if (!node) return
  const id = html?.match(/<img\b[^>]*\bsrc="\/community-file\/([a-f0-9-]{36})"/i)?.[1]
  if (!id) return
  const observer = new IntersectionObserver(([entry]) => {
    if (!entry.isIntersecting) return
    observer.disconnect()
    release = loadImage(node, id)
  })
  let release
  observer.observe(node)
  cleanup(() => {
    observer.disconnect()
    release?.()
    node.removeAttribute('src')
  })
})
</script>

<template>
  <img v-if="html?.includes('/community-file/')" ref="photo" alt="" class="thumb" />
</template>

<style scoped>
.thumb {
  width: clamp(54px, 9vw, 92px);
  height: clamp(50px, 8vw, 70px);
  flex: none;
  object-fit: cover;
  border: 1px solid var(--line);
  background: var(--soft);
  border-radius: 9px;
}
</style>
