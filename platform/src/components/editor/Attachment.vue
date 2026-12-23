<script setup>
import { ref, onMounted, onBeforeUnmount } from 'vue'
import { Download, Paperclip, X } from 'lucide-vue-next'
import { fetchMeta, fetchBlob } from './files'

const props = defineProps({ id: String, editable: Boolean })
defineEmits(['remove'])
const meta = ref()
const busy = ref(false)
const error = ref('')
const task = new AbortController()

onMounted(async () => {
  try {
    meta.value = await fetchMeta(props.id, task.signal)
  } catch {
    error.value = '附件暂不可用'
  }
})
onBeforeUnmount(() => task.abort())

async function download() {
  busy.value = true
  error.value = ''
  try {
    const blob = await fetchBlob(props.id, task.signal)
    const link = document.createElement('a')
    link.href = URL.createObjectURL(blob)
    link.download = meta.value.name
    link.click()
    setTimeout(() => URL.revokeObjectURL(link.href), 30000)
  } catch {
    error.value = '下载失败，请重试'
  } finally {
    busy.value = false
  }
}
</script>
<template>
  <div class="rich-file">
    <Paperclip />
    <span v-if="meta"
      >{{ meta.name }} <small>{{ Math.ceil(meta.size / 1024).toLocaleString() }} KB</small></span
    >
    <span v-else-if="!error">正在读取附件…</span>
    <span v-if="error" class="danger">{{ error }}</span>
    <button
      v-if="editable"
      type="button"
      title="移除附件"
      :aria-label="'移除附件 ' + (meta?.name || '')"
      @click="$emit('remove')"
    >
      <X />
    </button>
    <button
      v-else-if="meta"
      type="button"
      title="下载附件"
      :aria-label="'下载附件 ' + meta.name"
      :disabled="busy"
      @click="download"
    >
      <Download />
    </button>
  </div>
</template>
<style scoped>
.rich-file {
  display: flex;
  align-items: center;
  gap: 8px;
  color: #395354;
  background: var(--soft);
  padding: 6px 10px;
  border-radius: 7px;
  font-size: 13px;
  overflow-wrap: anywhere;
  margin-top: 6px;
}
.rich-file small {
  display: inline;
  font-size: 12px;
  white-space: nowrap;
}
.rich-file button {
  margin-left: auto;
  padding: 5px;
}
.rich-file svg {
  width: 16px;
  height: 16px;
}
</style>
