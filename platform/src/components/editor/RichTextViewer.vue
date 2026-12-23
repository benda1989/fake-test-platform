<script setup>
import { ref, watch } from 'vue'
import { X } from 'lucide-vue-next'
import { sanitized } from './sanitize'
import { imageId, loadImage } from './files'
import Attachment from './Attachment.vue'
import './rich.css'

const props = defineProps({ html: String, text: String, attachments: Array })
const body = ref()
const lightbox = ref()
const zoom = ref(null)

function enlarge(img) {
  if (!img.src) return
  zoom.value = { src: img.src, alt: img.alt }
  lightbox.value.showModal()
}

watch(
  [body, () => props.html],
  ([root, html], _, cleanup) => {
    if (!root || !html) return
    const fragment = sanitized(html)
    const dispose = []
    for (const img of fragment.querySelectorAll('img')) {
      const id = imageId(img.getAttribute('src'))
      img.removeAttribute('src')
      img.tabIndex = 0
      img.role = 'button'
      img.setAttribute('aria-label', '放大图片 ' + img.alt)
      img.onclick = (event) => {
        event.preventDefault()
        enlarge(img)
      }
      img.onkeydown = (event) => {
        if (event.key === 'Enter' || event.key === ' ') {
          event.preventDefault()
          enlarge(img)
        }
      }
      dispose.push(loadImage(img, id))
    }
    for (const code of fragment.querySelectorAll('pre')) {
      const wrap = document.createElement('div')
      wrap.className = 'snippet'
      const copy = document.createElement('button')
      copy.type = 'button'
      copy.textContent = '复制代码'
      copy.onclick = async () => {
        try {
          await navigator.clipboard.writeText(code.textContent)
          copy.textContent = '已复制'
        } catch {
          copy.textContent = '请手动复制'
        }
        setTimeout(() => {
          copy.textContent = '复制代码'
        }, 2000)
      }
      code.replaceWith(wrap)
      wrap.append(copy, code)
    }
    root.replaceChildren(fragment)
    cleanup(() => {
      lightbox.value?.close()
      dispose.forEach((fn) => fn())
    })
  },
  { flush: 'post' },
)
</script>
<template>
  <div class="rich-viewer prose">
    <div v-if="html" class="rich-body" ref="body"></div>
    <div v-else>{{ text }}</div>
    <Attachment v-for="id in attachments" :key="id" :id="id" />
    <dialog
      class="lightbox"
      ref="lightbox"
      aria-label="查看大图"
      @click="lightbox.close()"
      @cancel.stop
      @close="zoom = null"
    >
      <button type="button" aria-label="关闭大图"><X /></button>
      <img v-if="zoom" :src="zoom.src" :alt="zoom.alt" />
    </dialog>
  </div>
</template>
<style scoped>
.rich-viewer {
  min-width: 0;
}
.rich-viewer :deep(.rich-body img) {
  cursor: zoom-in;
}
.rich-viewer :deep(.snippet) {
  position: relative;
}
.rich-viewer :deep(.snippet button) {
  position: absolute;
  top: 8px;
  right: 8px;
  font-size: 12px;
  padding: 2px 6px;
  border-radius: 4px;
  background: #ffffff21;
  color: #e7f6f2;
}
.rich-viewer :deep(.snippet pre) {
  padding-top: 38px;
}
.lightbox {
  width: 96vw;
  height: 94dvh;
  box-shadow: none;
  max-width: 96vw;
  max-height: 94dvh;
  cursor: zoom-out;
  background: none;
  overflow: hidden;
}
.lightbox[open] {
  display: grid;
  place-items: center;
}
.lightbox::backdrop {
  background: #0b2024ce;
}
.lightbox img {
  display: block;
  max-width: 96vw;
  max-height: 94dvh;
}
.lightbox button {
  position: absolute;
  top: 10px;
  right: 10px;
  background: white;
  color: var(--accent);
  border-radius: 50%;
  width: 34px;
  height: 34px;
}
</style>
