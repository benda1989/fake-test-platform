<script setup>
import { ref, watch } from 'vue'
import Picture from './Picture.vue'
import { toast } from './store'
defineProps({ version: String, label: { type: String, default: 'Logo' } })
const image = defineModel()
const raw = ref(),
  zoom = ref(1),
  x = ref(50),
  y = ref(50)
async function choose(e) {
  const f = e.target.files[0]
  e.target.value = ''
  if (!f) return
  if (!['image/png', 'image/jpeg'].includes(f.type) || f.size > 2097152) return toast('请选择 2 MB 以内的 PNG 或 JPEG')
  try {
    const sig = Array.from(new Uint8Array(await f.slice(0, 4).arrayBuffer())).join(',')
    if (!sig.startsWith('255,216,255,') && sig !== '137,80,78,71') throw Error()
    const img = await createImageBitmap(f)
    if (img.width * img.height > 16000000 || Math.max(img.width, img.height) > 6000) throw Error()
    zoom.value = 1
    x.value = y.value = 50
    raw.value = img
  } catch {
    toast('图片无效或超过 1600 万像素')
  }
}
watch([raw, x, y, zoom], ([img, left, top, z]) => {
  if (!img) return
  const canvas = document.createElement('canvas')
  canvas.width = canvas.height = 320
  const n = Math.min(img.width, img.height) / z
  canvas
    .getContext('2d')
    .drawImage(img, ((img.width - n) * left) / 100, ((img.height - n) * top) / 100, n, n, 0, 0, 320, 320)
  image.value = canvas.toDataURL()
})
function clear(value) {
  raw.value = null
  image.value = value
}
</script>
<template>
  <div class="picture-field">
    <img v-if="image" class="portrait" :src="image" alt="裁剪预览" />
    <Picture v-else :version="image === undefined ? version : ''"
      ><span class="icon tone1">{{ label }}</span></Picture
    >
    <label
      >{{ label }} · PNG / JPEG，最大 2 MB<input type="file" accept="image/png,image/jpeg" @change="choose"
    /></label>
    <div v-if="raw">
      <label>缩放<input v-model="zoom" type="range" min="1" max="4" step=".05" /></label
      ><label>水平<input v-model="x" type="range" /></label><label>垂直<input v-model="y" type="range" /></label>
    </div>
    <button type="button" v-if="image !== undefined" @click="clear(undefined)">撤销选择</button
    ><button v-if="image || version" type="button" @click="clear('')">恢复默认</button>
  </div>
</template>
<style scoped>
.picture-field {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}
.picture-field .portrait {
  height: 70px;
  width: 70px;
}
.picture-field label {
  max-width: 100%;
  min-width: 0;
}
.picture-field input {
  width: 100%;
  min-width: 0;
}
</style>
