<script setup>
import { inWindow } from './activityPlan'
import EntryLogo from './EntryLogo.vue'
import { ref, computed, watch, onMounted, nextTick } from 'vue'
import { X, ArrowRight, Columns2, Plus } from 'lucide-vue-next'
import { can, online, show, fetchList, recruitingStatus, visibleActivities, activityLabel, searchPlaceholder } from './store'

const emit = defineEmits(['close', 'prepare'])
const modal = ref()
const props = defineProps({ initialItems: Array })
const initial = props.initialItems || visibleActivities.value
const status = 'active'
const options = ref(initial)
const search = ref('')
watch(
  search,
  async (key, _, cleanup) => {
    let stale = false
    cleanup(() => (stale = true))
    try {
      const page = await fetchList('activities', { status, size: 50, keyword: key })
      if (!stale)
        options.value = [
          ...new Map(
            [
              ...options.value.filter((a) => ids.value.includes(String(a.id))),
              ...page.items,
              ...(!key ? initial : []),
            ].map((a) => [a.id, a]),
          ).values(),
        ]
    } catch {
      if (!stale) error.value = '无法获取活动列表'
    }
  },
  { immediate: true },
)
const ids = ref(options.value.slice(0, 2).map((a) => String(a.id)))
const nextActivity = computed(() => options.value.find((a) => !ids.value.includes(String(a.id))))
const columns = ref()
async function addActivity() {
  if (!nextActivity.value) return
  ids.value.push(String(nextActivity.value.id))
  await nextTick()
  columns.value?.lastElementChild.querySelector('select').focus()
}
const results = ref([])
const error = ref('')
const mine = (id) => {
  const status = options.value.find((a) => String(a.id) === id)?.participation
  return status ? { participate_status: status } : null
}
const fields = { requirement: '参与要求', arrangement: '活动安排', content: '测试内容' }
function signIn() {
  emit('close')
  show('login')
}
onMounted(() => modal.value.showModal())
watch(
  ids,
  async (value, _, onCleanup) => {
    const controller = new AbortController()
    onCleanup(() => controller.abort())
    const previous = new Map(results.value.map((a) => [a.id, a]))
    results.value = []
    error.value = ''
    try {
      results.value = await Promise.all(
        value.map(async (id) => {
          if (previous.has(id)) return previous.get(id)
          const res = await fetch('/jeecg-boot/community/public/activities/' + id, { signal: controller.signal })
          if (!res.ok) throw new Error()
          const body = await res.json()
          if (body.id !== id || !['发布', '进行中'].includes(body.status)) throw new Error()
          return body
        }),
      )
    } catch {
      if (!controller.signal.aborted) error.value = '活动信息已变化或暂不可用，请重新选择。'
    }
  },
  { deep: true, immediate: true },
)
</script>
<template>
  <dialog
    ref="modal"
    :style="{ '--count': ids.length }"
    aria-label="对比活动要求"
    @cancel.prevent="emit('close')"
    @click.self="emit('close')"
  >
    <div class="bar">
      <h2><Columns2 />对比活动要求</h2>
      <div class="actions">
        <button v-if="nextActivity" @click="addActivity"><Plus />添加活动</button>
        <button aria-label="关闭" @click="emit('close')"><X /></button>
      </div>
    </div>
    <small class="hint" v-if="ids.length > 2">已选 {{ ids.length }} 项，左右滑动查看</small>
    <input class="outline" v-model="search" type="search" :placeholder="searchPlaceholder" aria-label="搜索可对比活动" />
    <div class="content">
      <div ref="columns" class="columns">
        <div v-for="(id, i) in ids" :key="i" class="picker">
          <EntryLogo kind="activities" :item="options.find((a) => String(a.id) === id)" />
          <select v-model="ids[i]" :aria-label="'活动 ' + (i + 1)">
            <option
              v-for="a in options"
              :key="a.id"
              :value="String(a.id)"
              :disabled="String(a.id) !== id && ids.includes(String(a.id))"
            >
              {{ a.title }}
            </option>
          </select>
          <button v-if="ids.length > 2" :aria-label="'移除第 ' + (i + 1) + ' 项'" @click="ids.splice(i, 1)">
            <X />
          </button>
        </div>
      </div>
      <p v-if="error" role="alert">{{ error }}</p>
      <p v-else-if="!results.length">正在读取活动信息…</p>
      <template v-else>
        <div class="columns">
          <div v-for="a in results" :key="a.id">
            <span class="tag">{{ activityLabel(a.status) }}</span
            ><small>活动 #{{ a.id }}</small>
            <h3>{{ a.title }}</h3>
          </div>
        </div>
        <div class="group" v-for="(label, key) in fields" :key="key">
          <strong>{{ label }}</strong>
          <div class="columns">
            <p v-for="a in results" :key="a.id">{{ a[key] }}</p>
          </div>
        </div>
        <div class="columns" v-if="can('signup:add') && can('ai:chat')">
          <div v-for="a in results" :key="a.id">
            <small v-if="mine(a.id)">{{ mine(a.id).participate_status }}</small>
            <button
              v-else-if="
                a.status === recruitingStatus &&
                inWindow(
                  options.find((x) => String(x.id) === a.id),
                  'recruit',
                )
              "
              @click="emit('prepare', a.id)"
            >
              预览报名 <ArrowRight />
            </button>
          </div>
        </div>
      </template>
    </div>
    <div v-if="!online && results.length" class="row login">
      <p>登录后可查询本人报名状态。</p>
      <button @click="signIn">去登录 <ArrowRight /></button>
    </div>
  </dialog>
</template>
<style scoped>
dialog {
  width: min(calc(var(--count) * 360px), 94vw);
}
.content {
  padding: 20px;
  overflow-x: auto;
}
.picker {
  --logo-size: 30px;
  gap: 6px;
  display: flex;
  align-items: center;
}
.picker select {
  flex: 1;
  text-overflow: ellipsis;
}
.picker button {
  width: 30px;
  height: 36px;
  color: var(--muted);
}
.picker button:hover {
  color: var(--accent);
}
.columns,
.group {
  min-width: calc(var(--count) * min(260px, 43vw));
}
.columns {
  display: grid;
  grid-template-columns: repeat(var(--count), minmax(0, 1fr));
  gap: 20px;
  margin-bottom: 15px;
}
.columns:last-child {
  margin-bottom: 0;
}
.columns small {
  display: inline-block;
  margin-left: 6px;
}
h3 {
  margin-top: 6px;
}
.group p {
  white-space: pre-wrap;
}
.group {
  border-top: 1px solid var(--line);
  padding-top: 12px;
  margin-bottom: 14px;
}
strong {
  position: sticky;
  left: 0;
  width: fit-content;
  display: block;
  color: var(--accent);
  font-size: 13px;
  margin-bottom: 5px;
}
.login {
  border-top: 1px solid var(--line);
  padding: 14px 20px;
}
.hint {
  display: none;
}
@media (max-width: 820px) {
  .hint {
    display: block;
    padding: 10px 14px 0;
  }
}
@media (max-width: 600px) {
  .bar {
    gap: 6px;
    padding: 14px 12px;
  }
  .bar h2 {
    font-size: 16px;
  }
  .content {
    padding: 14px;
  }
  .columns {
    gap: 12px;
  }
  select {
    font-size: 13px;
    padding: 8px 3px;
  }
}
</style>
