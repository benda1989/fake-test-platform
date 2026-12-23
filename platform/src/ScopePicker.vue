<script setup>
import { ref, watch, computed } from 'vue'
import { request, toast, searchPlaceholder } from './store'
const props = defineProps({ dimension: String, state: Object })
const selected = defineModel({ required: true })
const keyword = ref(''),
  page = ref(1),
  result = ref({ items: [], total: 0 })
const title = computed(() => (props.dimension === 'product' ? '产品' : '板块'))
function remember(rows) {
  const names = props.state[props.dimension + 'Names']
  for (const row of rows) if (!names.some((x) => x.item === row.item)) names.push({ ...row, status: 1 })
}
const url = (all = false) =>
  'community/scope/options?' +
  new URLSearchParams({ dimension: props.dimension, keyword: keyword.value, page: page.value, all })
watch(keyword, () => (page.value = 1))
watch(
  [keyword, page],
  (_, __, cleanup) => {
    let live = true
    const timer = setTimeout(async () => {
      try {
        const data = await request(url())
        if (live) {
          result.value = data
          remember(data.items)
        }
      } catch (e) {
        toast(e.message)
      }
    }, 150)
    cleanup(() => {
      live = false
      clearTimeout(timer)
    })
  },
  { immediate: true },
)
async function addAll() {
  try {
    const data = await request(url(true))
    remember(data.items)
    selected.value = [...new Set([...selected.value, ...data.items.map((r) => r.item)])]
  } catch (e) {
    toast(e.message)
  }
}
const names = computed(
  () =>
    new Map(props.state[props.dimension + 'Names'].map((x) => [x.item, x.name + (x.status ? '' : '（停用）')])),
)
</script>
<template>
  <div class="picker">
    <input
      type="search"
      v-model="keyword"
      :placeholder="searchPlaceholder"
      :aria-label="'搜索' + title"
      @keydown.enter.prevent
    />
    <div class="options">
      <label class="check" v-for="row in result.items" :key="row.item"
        ><input type="checkbox" v-model="selected" :value="row.item" />{{ row.name }}</label
      >
    </div>
    <div class="picker-tools">
      <div>
        <button type="button" @click="addAll" :disabled="!result.total">全选匹配的 {{ result.total }} 项</button>
        <button type="button" @click="selected = []" :disabled="!selected.length">清空已选</button>
      </div>
      <div v-if="result.total > 12">
        <button type="button" :disabled="page <= 1" @click="page--">上一页</button>
        <span>{{ page }} / {{ Math.ceil(result.total / 12) }}</span>
        <button type="button" :disabled="page * 12 >= result.total" @click="page++">下一页</button>
      </div>
    </div>
    <details>
      <summary>已选 {{ selected.length }} 项</summary>
      <div class="options">
        <button
          type="button"
          v-for="id in selected"
          :key="id"
          @click="selected = selected.filter((x) => x !== id)"
        >
          {{ names.get(id) || id }} ×
        </button>
      </div>
    </details>
  </div>
</template>
<style scoped>
.picker {
  display: grid;
  gap: 10px;
  min-width: 0;
}
.options {
  display: flex;
  gap: 8px 18px;
  flex-wrap: wrap;
  max-height: 180px;
  overflow: auto;
}
.picker > .options {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 184px), 1fr));
  gap: 10px 14px;
  padding: 3px 0;
  max-height: 206px;
}
.picker > .options .check {
  flex-wrap: nowrap;
  cursor: pointer;
  overflow-wrap: anywhere;
}
.check input { margin: 0; flex-shrink: 0 }
.picker-tools, .picker-tools > div {
  display: flex;
  align-items: center;
  gap: 8px 14px;
  flex-wrap: wrap;
}
.picker-tools {
  border-top: 1px solid var(--line);
  padding-top: 10px;
  justify-content: space-between;
  font-size: 13px;
  color: var(--muted);
}
.picker-tools button { font-size: inherit }
.picker-tools button:disabled { cursor: default; color: var(--muted) }
details .options { margin-top: 8px }
@media (max-width: 600px) {
  .picker > .options { grid-template-columns: repeat(auto-fit, minmax(min(100%, 120px), 1fr)) }
}
summary {
  cursor: pointer;
}
</style>
