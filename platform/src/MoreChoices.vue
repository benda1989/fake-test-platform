<script setup>
import { ref, watch } from 'vue'
import { data, fetchList, toast, admin, searchPlaceholder } from './store'
const props = defineProps({ kind: String, joined: Boolean })
const names = { activities: '活动', circles: '圈子', categories: '板块' }
const keyword = ref(''),
  ready = ref(false),
  matches = ref([]),
  page = ref(1),
  next = ref(false)
watch(
  () => data.value[props.kind].length,
  (n) => {
    if (n >= 50) ready.value = true
  },
  { immediate: true },
)
watch(keyword, () => (page.value = 1))
watch([keyword, page], ([key, p], _, cleanup) => {
  if (!key.trim()) {
    matches.value = []
    return
  }
  let stale = false
  const timer = setTimeout(async () => {
    try {
      const result = await fetchList(props.kind, {
        keyword: key,
        feedbackChoices: !admin && props.kind === 'activities',
        page: p,
        size: 20,
        joined: props.joined ? 'true' : '',
      })
      if (stale) return
      next.value = !!result.cursor
      matches.value = result.items
    } catch (e) {
      if (!stale) toast(e.message)
    }
  }, 180)
  cleanup(() => {
    stale = true
    clearTimeout(timer)
  })
})
function choose(item) {
  if (!data.value[props.kind].some((i) => i.id === item.id)) data.value[props.kind].push(item)
  keyword.value = ''
  emit('select', item.id)
}
const emit = defineEmits(['select'])
</script>
<template>
  <details v-if="ready">
    <summary>查找更多{{ names[kind] }}</summary>
    <input type="search" v-model="keyword" :placeholder="searchPlaceholder" :aria-label="'搜索' + names[kind]" />
    <div class="choices-more" v-if="keyword">
      <button type="button" v-for="i in matches" :key="i.id" @click="choose(i)">{{ i.name || i.title }}</button>
      <button v-if="page > 1" type="button" @click="page--">上一页</button>
      <button v-if="next" type="button" @click="page++">下一页</button>
    </div>
  </details>
</template>
<style scoped>
details {
  max-width: 100%;
  padding: 5px;
  color: var(--accent);
  font-size: 14px;
  cursor: pointer;
}
.choices-more {
  display: grid;
  gap: 6px;
  max-height: 200px;
  overflow: auto;
}
</style>
