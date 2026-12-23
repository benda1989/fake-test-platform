<script setup>
import { computed, ref, watch } from 'vue'
import { data, blocked, request, go, load, toast, clean, navigateList, openDiscussion, show, fetchList, searchPlaceholder } from './store'
import { openIssue } from './feedback'
import Like from './Like.vue'
import EntryLogo from './EntryLogo.vue'
const state = computed(() => data.value.dashboard)
const sources = { posts: '条件讨论', activities: '测试活动', issues: '我的反馈' }
const draft = ref(),
  preview = ref(),
  busy = ref(false),
  circles = ref([]),
  categories = ref([])
const sorts = {
  hot: '最热（近 7 天）',
  likes: '点赞最多',
  recent: '最近回复',
  replies: '回复最多',
  oldest: '最早发布',
  created: '最近创建',
}
const names = {
  scope: '范围',
  category: '板块',
  circle: '圈子',
  circles: '圈子',
  keyword: '关键词',
  createdWithinDays: '最近天数',
  activity: '活动',
  product: '产品',
  status: '状态',
  type: '类型',
  tab: '待办',
  sort: '排序',
}
const values = { joined: '已加入圈子', private: '圈内讨论', mine: '我的发帖', public: '公开讨论', ...sorts }
const checks = { available: '我可报名', signed: '我已报名', unanswered: '无回复' }
function description(c) {
  return (
    Object.entries(c.filters)
      .map(([k, v]) => {
        if (checks[k]) return checks[k]
        if (k === 'createdWithinDays') return '近 ' + v + ' 天'
        if (k === 'circles' || k === 'circle')
          return String(v)
            .split(',')
            .map((id) => circles.value.find((i) => i.id == id)?.name || '圈子 #' + id)
            .join('、')
        if (k === 'category') return categories.value.find((i) => i.id == v)?.name || '板块 #' + v
        return values[v] || names[k] + ' · ' + v
      })
      .join(' · ') || sources[c.source] + ' · 默认排序'
  )
}
function add() {
  if (draft.value.cards.length >= 6) return toast('最多添加六张卡片')
  draft.value.cards.push({
    id: crypto.randomUUID().replaceAll('-', ''),
    source: 'posts',
    title: sources.posts,
    limit: 5,
    filters: {},
    hidden: false,
    collapseWhenEmpty: false,
  })
}
async function start(layout) {
  const snapshot = await request('community/dashboard')
  if (!snapshot.enabled) return toast('个性化首页已停用')
  draft.value = layout || {
    version: snapshot.version,
    cards: JSON.parse(JSON.stringify(snapshot.cards.map((c) => c.rule))),
  }
  try {
    const [g, c] = await Promise.all([
      fetchList('circles', { joined: true, size: 50 }),
      fetchList('categories', { size: 50 }),
    ])
    circles.value = g.items
    categories.value = c.items
  } catch (e) {
    toast(e.message)
  }
}
watch(draft, () => (preview.value = null), { deep: true })
function move(i, step) {
  const a = draft.value.cards
  a.splice(i + step, 0, ...a.splice(i, 1))
}
function remove(i) {
  if (confirm('从首页移除这张卡片？')) draft.value.cards.splice(i, 1)
}
async function act(mode) {
  if (busy.value) return
  if (mode === 'reset' && !confirm('移除全部自定义卡片并恢复默认首页？')) return
  busy.value = true
  try {
    const source = ['undo', 'reset'].includes(mode) ? { version: state.value.version, cards: [] } : draft.value
    const body = { ...source, cards: source.cards.map((c) => ({ ...c, filters: clean(c.filters) })) }
    if (mode === 'preview') {
      preview.value = await request('community/dashboard/preview', body)
      return
    }
    await request('community/dashboard/save?undo=' + (mode === 'undo'), body)
    draft.value = null
    go('home')
    await load()
    toast(mode === 'undo' ? '已撤销上次保存' : '首页已更新')
  } catch (e) {
    toast(e.message)
  } finally {
    busy.value = false
  }
}
function visit(c, i) {
  if (c.source === 'issues') openIssue(i.id)
  else if (c.source === 'posts') openDiscussion(i.id)
  else show('activityInfo', i)
}
function all(c) {
  const f = { ...c.filters }
  if (c.source === 'activities') delete f.sort
  for (const k of ['category', 'activity', 'circle']) if (f[k]) f[k] = Number(f[k])
  for (const k in checks) if (f[k]) f[k] = true
  navigateList(c.source, f)
}
function selectSource(c) {
  c.title = sources[c.source]
  c.filters = {}
}
function choose(c, e) {
  c.filters.circles = Array.from(e.target.selectedOptions, (o) => o.value).join(',')
  delete c.filters.circle
}
function lastEdit(e) {
  start(e.detail).catch((e) => toast(e.message))
}
import { onMounted, onUnmounted } from 'vue'
onMounted(() => window.addEventListener('edit-dashboard', lastEdit))
onUnmounted(() => window.removeEventListener('edit-dashboard', lastEdit))
</script>
<template>
  <div class="dash" v-if="state?.enabled !== false">
    <div v-if="!blocked && (state?.undo || state?.cards.length)" class="actions dash-tools">
      <button v-if="state?.undo" @click="act('undo')">撤销上次保存</button>
      <button v-if="state?.cards.length" @click="act('reset')">恢复默认</button>
    </div>
    <section v-if="draft && !blocked" class="panel fields">
      <div class="row">
        <h2>编辑首页 · {{ draft.cards.length }} / 6</h2>
        <button @click="draft = null">取消</button>
      </div>
      <div v-for="(c, i) in draft.cards" class="rule" :key="c.id">
        <div class="row">
          <b>第 {{ i + 1 }} 张</b>
          <div class="actions">
            <button :disabled="!i" @click="move(i, -1)">上移</button
            ><button :disabled="i === draft.cards.length - 1" @click="move(i, 1)">下移</button
            ><button @click="remove(i)">移除</button>
          </div>
        </div>
        <div class="options">
          <label>标题<input maxlength="40" v-model.trim="c.title" /></label>
          <label
            >来源<select v-model="c.source" @change="selectSource(c)">
              <option v-for="(name, id) in sources" :key="id" :value="id">{{ name }}</option>
            </select></label
          >
          <label
            >条数<select v-model="c.limit">
              <option v-for="n in [3, 5, 10]" :key="n" :value="n">{{ n }} 条</option>
            </select></label
          >
          <label>关键词<input v-model.trim="c.filters.keyword" maxlength="100" :placeholder="searchPlaceholder" /></label>
          <label
            >排序<select v-model="c.filters.sort">
              <option :value="undefined">默认排序</option>
              <template v-if="c.source === 'issues'"
                ><option v-for="s in ['最近更新', '最早更新', '最新提交', '最早提交']" :key="s">
                  {{ s }}
                </option></template
              >
              <template v-else
                ><option
                  v-for="s in c.source === 'posts' ? ['recent', 'replies', 'hot', 'likes'] : ['oldest', 'created']"
                  :value="s"
                  :key="s"
                >
                  {{ sorts[s] }}
                </option></template
              >
            </select></label
          >
          <template v-if="c.source === 'posts'">
            <label
              >讨论范围<select v-model="c.filters.scope">
                <option :value="undefined">全部可见</option>
                <option value="joined">我加入的圈子</option>
                <option value="mine">我的发帖</option>
                <option value="public">公开讨论</option>
                <option value="private">圈内讨论</option>
              </select></label
            >
            <label
              >板块<select v-model="c.filters.category">
                <option :value="undefined">全部板块</option>
                <option v-for="item in categories" :key="item.id" :value="String(item.id)">{{ item.name }}</option>
              </select></label
            >
            <label
              >近几天<input type="number" min="1" max="365" v-model="c.filters.createdWithinDays" placeholder="不限"
            /></label>
            <label v-if="circles.length"
              >指定圈子（可多选）<select multiple @change="choose(c, $event)">
                <option
                  v-for="g in circles"
                  :key="g.id"
                  :value="g.id"
                  :selected="
                    String(c.filters.circles || c.filters.circle || '')
                      .split(',')
                      .includes(String(g.id))
                  "
                >
                  {{ g.name }}
                </option>
              </select></label
            >
            <label
              ><input type="checkbox" v-model="c.filters.unanswered" true-value="true" false-value="" />无回复</label
            >
          </template>
          <template v-if="c.source === 'activities'"
            ><label
              ><input type="checkbox" v-model="c.filters.available" true-value="true" false-value="" />我可报名</label
            ><label
              >活动状态<select v-model="c.filters.status">
                <option :value="undefined">全部状态</option>
                <option value="发布">招募中</option>
                <option>待测试</option>
                <option>进行中</option>
              </select></label
            ></template
          >
          <label v-if="c.source === 'issues'"
            >反馈状态<select v-model="c.filters.tab">
              <option v-for="s in ['全部', '待我补充', '待处理', '处理中', '已解决', '已关闭']" :key="s">
                {{ s }}
              </option>
            </select></label
          >
          <label><input type="checkbox" v-model="c.collapseWhenEmpty" />空时收起</label>
          <label><input type="checkbox" v-model="c.hidden" />隐藏</label
          ><button @click="c.filters = {}">清空条件</button>
        </div>
        <small>{{ description(c) }}</small>
        <p v-if="preview">{{ preview.cards[i].items.map((x) => x.title).join(' · ') || '暂无匹配' }}</p>
      </div>
      <div class="actions">
        <button :disabled="draft.cards.length >= 6" @click="add()">添加卡片</button
        ><button class="outline" :disabled="busy" @click="act('preview')">预览首页</button
        ><button class="primary" :disabled="busy || !preview" @click="act('save')">保存首页</button>
      </div>
    </section>
    <div v-if="(!draft || blocked) && state?.cards.length" class="grid personal-cards">
      <template v-for="{ rule: c, items, error } in state?.cards" :key="c.id">
        <section class="panel" v-if="!c.hidden && (error || !c.collapseWhenEmpty || items?.length)">
          <div class="bar">
            <h2>{{ c.title }}</h2>
            <button v-if="!error" @click="all(c)">查看全部</button>
          </div>
          <small>{{ description(c) }} · 最多 {{ c.limit }} 条</small>
          <div v-if="error || !items?.length" class="empty">
            {{ error || '暂无匹配' }} <button v-if="!blocked" @click="start()">编辑条件</button
            ><button v-if="error" @click="load()">重试</button>
          </div>
          <div class="topic" v-for="item in items" :key="item.id">
            <button @click="visit(c, item)">
              <EntryLogo v-if="c.source === 'activities'" kind="activities" :item="item" />{{ item.title }}
            </button>
            <Like v-if="c.source === 'posts'" :item="item" :kind="c.source" :hot="c.filters.sort === 'hot'" />
          </div>
        </section>
      </template>
    </div>
  </div>
</template>
<style scoped>
.dash-tools {
  justify-content: flex-end;
  margin: 12px 0;
}
.personal-cards > section > small {
  padding: 10px 20px;
}
.rule {
  padding: 14px;
  border: 1px solid var(--line);
  border-radius: 10px;
}
.options {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(175px, 100%), 1fr));
  gap: 10px;
  margin: 12px 0;
}
.options label {
  min-width: 0;
}
.options input:not([type='checkbox']),
.options select {
  min-width: 0;
  width: 100%;
}
.options input[type='checkbox'] {
  width: 16px;
}
.options label:has(input[type='checkbox']) {
  display: flex;
  align-items: center;
}
.dash .actions {
  flex-wrap: wrap;
}
.personal-cards .topic > button {
  white-space: normal;
  text-align: left;
  flex: 1;
  min-width: 0;
  overflow-wrap: anywhere;
}
.personal-cards h2 {
  min-width: 0;
}
</style>
