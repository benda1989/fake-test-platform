<script setup>
import { computed, onMounted, ref } from 'vue'
import { ChevronRight } from 'lucide-vue-next'
import { can, fetchList, recruitingStatus, request } from './store'

const props = defineProps({ folded: Boolean, disabled: Boolean })
const emit = defineEmits(['choose'])
const menu = ref()
const catalog = ref({})

// Use the agent's own public candidate window. Eligibility is checked separately for this member.
let version = 0
async function refresh() {
  const current = ++version
  catalog.value = {}
  const [activities, eligible, circles, categories] = await Promise.allSettled([
    request('community/public/activities?limit=10'),
    can('signup:add') ? fetchList('activities', { available: true, size: 10 }, false) : null,
    request('community/public/circles?limit=10'),
    can('category:manage') ? fetchList('categories', { size: 50 }, false) : null,
  ])
  if (version !== current) return
  catalog.value = {
    activities: activities.value?.items,
    eligible: eligible.value?.items,
    circles: circles.value?.items,
    categories: categories.value?.items,
  }
}

onMounted(() => {
  if (!props.folded) refresh()
})

// Only interpolate known topic phrases, never arbitrary text from a title into a command.
const topics = [
  '年鉴指标口径核对', '跨学科理论检索', '量表题项拆分', '每周提醒摘要',
  '宽题和窄题', '笔记找回原文', '荐刊结果', '数据看板', '移动端', '消息中心',
]
const groups = computed(() => {
  const { activities = [], eligible = [], circles = [], categories = [] } = catalog.value
  const member = can('signup:add')
  const tests = [member ? ['我还能报名哪些测试活动？'] : ['查看开放活动']]
  const subjects = new Map()
  for (const topic of topics) {
    const matches = activities.filter((a) => a.title.includes(topic))
    if (matches.length !== 1 || matches[0].status !== recruitingStatus) continue
    const id = String(matches[0].id)
    if (!subjects.has(id)) subjects.set(id, topic)
  }
  const [left, right] = subjects.values()
  if (right) {
    tests.push([`对比${left}和${right}`, `比较${left}和${right}两个活动的参与要求和安排。`])
  }
  const signup = member && [...subjects].find(([id]) => eligible.some((item) => String(item.id) === id))?.[1]
  if (signup) tests.push([`预览报名 · ${signup}`, `帮我报名“${signup}”活动，先看看参与要求。`])

  const community = [['最近有哪些公开讨论？']]
  if (can('circle:join')) community.push(['我还能加入哪些圈子？'])
  const product = ['写作助手', '数据看板', '工作台', '移动端'].find((tag) =>
    circles.some((row) => row.label?.includes(tag)))
  community.push(product ? [`有哪些“${product}”圈子？`] : ['有哪些圈子？'])

  const mine = []
  if (member) mine.push(['查看参与中的测试', '我的报名里有哪些状态为“参与中”的活动？'])
  if (can('issue:add')) mine.push(
    ['查看反馈和最新回复', '我提交过哪些反馈？请列出最新回复。'],
    ['建议增加测试提醒', '提交建议：希望在测试开始前一天提醒我'],
  )

  const manage = []
  if (can('activity:publish')) manage.push(['起草文献批注同步测试', '发布一个文献批注同步测试活动'])
  if (can('category:manage') && categories.findIndex((row) => row.name === '经验分享') > 0)
    manage.push(['把经验分享排到第一位'])
  return [
    { title: '测试活动', rows: tests },
    { title: '讨论与圈子', rows: community },
    { title: '我的参与', rows: mine },
    { title: '社区管理', rows: manage },
  ].filter((group) => group.rows.length)
})

function choose(prompt) {
  if (props.folded) menu.value.open = false
  emit('choose', prompt)
}
</script>

<template>
  <component :is="folded ? 'details' : 'div'" ref="menu" class="prompts" @toggle="$event.target.open && refresh()">
    <summary v-if="folded">常用指令</summary>
    <div class="shortcut-groups">
      <section v-for="group in groups" :key="group.title" :aria-label="group.title">
        <button
          v-for="[label, prompt = label] in group.rows"
          :key="label"
          :title="prompt"
          :disabled="disabled"
          @click="choose(prompt)"
        >
          {{ label }}<ChevronRight />
        </button>
      </section>
    </div>
  </component>
</template>

<style scoped>
summary { color: var(--muted); cursor: pointer; font-size: 13px; }
details .shortcut-groups { margin-block: 14px; }
.shortcut-groups { display: grid; align-items: start; gap: 18px; }
.shortcut-groups section { display: flex; flex-direction: column; gap: 5px; }
button {
  display: flex;
  width: 100%;
  justify-content: space-between;
  text-align: left;
  font-size: 14px;
  font-weight: 500;
  padding: 8px 11px;
  gap: 5px;
  background: var(--soft);
  border-radius: 9px;
}
button svg { width: 15px; height: 15px; color: var(--accent); flex-shrink: 0; }
button:hover:not(:disabled) { color: var(--accent); background: color-mix(in srgb, var(--accent) 11%, white); }
.expanded .shortcut-groups { margin-top: 3vh; gap: 24px; }
.expanded button { padding: 13px; background: white; border: 1px solid var(--line); font-size: 15px; }
@media (min-width: 740px) {
  .expanded .shortcut-groups { grid-template-columns: repeat(2,minmax(0,1fr)); }
}
</style>
