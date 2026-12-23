<script setup>
import { computed } from 'vue'

const props = defineProps({ total: { type: Number, default: 0 } })
const page = defineModel('page', { type: Number, required: true })
const size = defineModel('size', { type: Number, required: true })
const pages = computed(() => Math.max(1, Math.ceil(props.total / size.value)))

function jump(input) {
  const value = input.valueAsNumber
  if (Number.isInteger(value)) page.value = Math.max(1, Math.min(pages.value, value))
  input.value = String(page.value)
}
</script>

<template>
  <div class="bar filters people-pager">
    <div>
      共 {{ total }} 人
      <select v-model="size" aria-label="每页条数">
        <option :value="20">20 条</option>
        <option :value="50">50 条</option>
      </select>
    </div>
    <div>
      <button :disabled="page <= 1" @click="page--">上一页</button>
      <input
        :value="page"
        type="number"
        min="1"
        :max="pages"
        aria-label="跳页"
        @change="jump($event.target)"
        @keydown.enter.prevent="$event.target.blur()"
      />
      <button :disabled="page >= pages" @click="page++">下一页</button>
    </div>
  </div>
</template>

<style scoped>
.bar.people-pager { gap: 12px }
.people-pager > div { display: flex; align-items: center; gap: inherit }
.people-pager button { color: var(--muted); font-size: 13px }
.bar.people-pager input { width: 70px }
@media (max-width: 480px) {
  .bar.people-pager { padding: 12px; gap: 8px; justify-content: center }
  .people-pager select { padding-inline: 6px }
  .bar.people-pager input { width: 54px; padding-inline: 5px }
}
</style>
