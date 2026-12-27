<script setup>
import ActivityRoute from './ActivityRoute.vue'
import {routeFields} from './activityRoute'
import { ref, computed, watch, nextTick, onMounted, onUnmounted } from 'vue'
import {
  Video,
  Trash2,
  Sparkles,
  Maximize2,
  Minimize2,
  X,
  Send,
  Clock3,
  CircleCheck,
  ChevronRight,
  ArrowRight,
  UserRound,
} from 'lucide-vue-next'
import AvatarPlayer from './AvatarPlayer.vue'
import AssistantShortcuts from './AssistantShortcuts.vue'
import { useFloatingWindow } from './floatingWindow'
import { openIssue } from './feedback'
import { activityLabel, recruitingStatus, fetchList, request, load, online, show, can, go, data, filter, openDiscussion } from './store'

const assistantName = 'AI助理'
const open = ref(false),
  waiting = ref(false),
  text = ref(''),
  list = ref(),
  messages = ref([]),
  now = ref(Date.now())
const pending = ref(null)
const previewActivity = ref(null)
const dock = ref()
const input = ref()
const { target, expanded, maximize, restore, checkWindow, focusWindow } = useFloatingWindow(
  'community-assistant-position',
  assistantName + ' · 产品共创社区',
  () => {
    if (open.value) input.value?.focus({ preventScroll: true })
    if (pending.value && list.value) list.value.scrollTop = list.value.scrollHeight
  },
)
const avatarOn = ref(false)
const playbackId = ref('')
watch(expanded, (value) => { if (!value) avatarOn.value = false }, { flush: 'sync' })
function dismiss() {
  open.value = false
  restore()
}
function chooseShortcut(prompt) {
  text.value = prompt
  nextTick(() => input.value?.focus({ preventScroll: true }))
}
const stepLabels = {
  list_my_posts: '查我发表的帖子',
  list_received_replies: '查我收到的回复',
  list_sent_replies: '查我发出的回复',
  list_received_likes: '查我收到的赞',
  list_given_likes: '查我点过赞的内容',
  list_trending: '查近七天热度榜',
  list_top_liked: '查累计获赞榜',
  list_products: '查可用产品',
  list_activity_schedules: '查活动排期',
  list_open_activities: '查开放活动',
  get_activity: '核对活动详情',
  list_circles: '查圈子和加入状态',
  list_categories: '查板块',
  list_public_posts: '查公开讨论',
  list_my_signups: '查本人报名',
  list_my_issues: '查本人反馈',
  prepare_signup: '生成报名预览',
  suggest: '整理建议',
  publish: '起草活动',
  like: '预览点赞',
  unlike: '预览取消点赞',
  first: '预览排序',
  dashboard: '定制个人首页',
  view: '调整个人首页',
}
function trace(result) {
  if (!result.data?.provider) return ''
  return result.toolCalls
    .map((step) => (step.source === 'mcp' ? 'MCP · ' : '') + (stepLabels[step.name] || step.name))
    .join(' → ')
}
const actions = {
  like: ['确认点赞', null, '对象编号'],
  unlike: ['确认取消点赞', null, '对象编号'],
  dashboard: ['确认更新首页', 'home', '首页卡片'],
  prepare_signup: ['确认报名', 'signups', '报名编号'],
  first: ['确认置顶', 'home', '板块编号'],
  suggest: ['确认提交', 'issues', '建议编号'],
  publish: ['确认发布', 'activities', '活动编号'],
}
const resultLabels = {
  list_my_posts: '我发表的帖子',
  list_received_replies: '我收到的回复',
  list_sent_replies: '我发出的回复',
  list_received_likes: '我收到的赞',
  list_given_likes: '我点过赞的内容',
  list_trending: '近七天热度榜',
  list_top_liked: '累计获赞榜',
  list_products: '可用产品',
  list_activity_schedules: '活动排期',
  list_public_posts: '最近的公开讨论',
  list_my_issues: '你的反馈进度与最新回复',
  list_my_signups: '你的报名记录',
}
const destinations = {
  list_joinable_circles: ['circles', '去圈子页加入'],
  list_my_circles: ['circles', '查看圈子'],
  list_circles: ['circles', '查看圈子'],
  list_categories: ['posts', '查看板块讨论'],
  list_my_posts: ['posts', '查看讨论'],
  list_public_posts: ['posts', '查看讨论'],
  list_my_signups: ['signups', '查看报名'],
  list_my_issues: ['issues', '查看时间线'],
}
function visitRecord(tool, record) {
  dismiss()
  if (tool === 'list_my_issues') return openIssue(record.id)
  if (tool === 'list_public_posts' || tool === 'list_my_posts') return openDiscussion(record.id)
  if (tool === 'list_categories') {
    go('posts', record.id)
  } else {
    go(destinations[tool][0])
    filter.value = record.title
  }
}
const labels = {
  activityId: '活动编号',
  categoryId: '板块编号',
  type: '类型',
  content: '内容',
  requirement: '参与要求',
  arrangement: '活动安排',
  status: '状态',
  signupStatus: '我的报名',
  change: '变更',
}
const seconds = computed(() => Math.max(0, Math.ceil(((pending.value?.due || 0) - now.value) / 1000)))
const previewStatus = computed(() => {
  if (pending.value?.retry) return '待核对'
  return seconds.value ? '待确认' : '已过期'
})
const clearing = ref(false)
const sessionError = ref('')
const preference = ref('')
let expiresAt = 0
let sessionId = ''
let opening
let epoch = 0
let channel
function acceptSession(session) {
  if (!active) return
  if (!channel && session.channel && window.BroadcastChannel) {
    channel = new BroadcastChannel('community-conversation-' + session.channel)
    channel.onmessage = forgetPage
  }
  channel?.postMessage('reset')
  sessionId = session.sessionId
  preference.value = session.preference || ''
  expiresAt = Date.now() + session.ttlSeconds * 1000
}
function ensureSession() {
  if (sessionId) return Promise.resolve()
  if (!opening) {
    opening = request('community/ai/session', {})
      .then(acceptSession)
      .finally(() => {
        opening = undefined
      })
  }
  return opening
}
function forgetPage() {
  avatarOn.value = false
  playbackId.value = ''
  epoch++
  preference.value = ''
  sessionId = ''
  expiresAt = 0
  sessionError.value = ''
  messages.value = []
  pending.value = null
  text.value = ''
  waiting.value = false
  now.value = Date.now()
}
function checkExpiry() {
  if (expiresAt && Date.now() >= expiresAt && !clearing.value) {
    forgetPage()
  }
}
async function clearConversation() {
  if (clearing.value || waiting.value) return
  playbackId.value = ''
  clearing.value = true
  sessionError.value = ''
  try {
    await ensureSession()
    if (!active) return
    const session = await request('community/ai/clear', {}, 'POST', sessionId)
    if (!active) return
    forgetPage()
    acceptSession(session)
  } catch (error) {
    if (error.status === 410 || error.code === 'SESSION_REPLACED') forgetPage()
    sessionError.value = error.message
  } finally {
    clearing.value = false
    nextTick(() => input.value?.focus({ preventScroll: true }))
  }
}
function restorePage(event) {
  if (!event.persisted) return
  forgetPage()
  if (online.value)
    ensureSession().catch(() => {
      sessionError.value = '暂时无法建立对话，请稍后重试。'
    })
}
onMounted(() => {
  window.addEventListener('pageshow', restorePage)
  if (online.value)
    ensureSession().catch(() => {
      sessionError.value = '暂时无法建立对话，请稍后重试。'
    })
  window.addEventListener('focus', checkExpiry)
})
onUnmounted(() => {
  window.removeEventListener('pageshow', restorePage)
  window.removeEventListener('focus', checkExpiry)
})

let active = true
const timer = setInterval(() => {
  checkExpiry()
  checkWindow()
  if (pending.value) now.value = Date.now()
}, 1000)
onUnmounted(() => {
  active = false
  channel?.close()
  clearInterval(timer)
})

async function run(endpoint, body) {
  if (waiting.value || clearing.value) return
  playbackId.value = ''
  const version = epoch
  waiting.value = true
  sessionError.value = ''
  try {
    await ensureSession()
    if (!active || version !== epoch) return
    if (endpoint === 'agent') body.sessionId = sessionId
    const result = await request('community/ai/' + endpoint, body, 'POST', sessionId)
    if (!active || version !== epoch) return
    if (endpoint === 'preference') {
      preference.value = result.preference
      messages.value.push({ text: result.preference ? '已保存，下次对话也会参考这条偏好。' : '已删除长期偏好。' })
      return
    }
    if (result.data?.ttlSeconds) {
      expiresAt = Date.now() + result.data.ttlSeconds * 1000
      const { turnCount } = result.data
      const starts = messages.value.flatMap((m, i) => (m.mine ? [i] : []))
      if (starts.length > turnCount) messages.value.splice(0, starts[starts.length - turnCount])
    }
    const tool = result.toolCalls?.at(-1)?.name
    const msg = { text: result.reply, tool, trace: trace(result), ...result.data }
    if (msg.suggestion && preference.value && msg.suggestion !== preference.value) {
      msg.suggestion = preference.value + '；' + msg.suggestion
    }
    if (result.result === 'pending') {
      now.value = Date.now()
      pending.value = { ...msg, route:routeFields(), due: now.value + result.data.expiresIn * 1000 }
      previewActivity.value = null
      if (msg.fields?.activityId) {
        const id = msg.fields.activityId
        fetchList('activities', { id }, false)
          .then(({ items: [a] }) => {
            if (
              pending.value?.actionId === msg.actionId &&
              (a?.content_html || a?.attachment_ids || a?.requirement_html || a?.arrangement_html)
            )
              previewActivity.value = a
          })
          .catch(() => {})
      }
    } else {
      if (endpoint === 'confirm' || endpoint === 'cancel') pending.value = null
      messages.value.push(msg)
      if (result.result === 'answer') playbackId.value = result.data?.playbackId || ''
      if (result.result === 'success') {
        try {
          await load()
        } catch {
          messages.value.push({ text: '操作已完成，页面数据刷新失败，请稍后刷新。' })
        }
        if (!active) return
        if (tool === 'suggest') openIssue(msg.objectId)
        else go(actions[tool]?.[1] || 'home')
      }
    }
  } catch (e) {
    if (!active || version !== epoch) return
    if (e.status === 410 || e.code === 'SESSION_REPLACED') {
      forgetPage()
      sessionError.value = e.message
      return
    }
    if (endpoint === 'preference') {
      sessionError.value = e.message
      return
    }
    if (pending.value && (!e.status || e.status >= 500)) {
      pending.value.retry = endpoint
      pending.value.error = '未收到回执。请用原请求重试，系统会核对是否已经提交。'
    } else {
      pending.value = null
      messages.value.push({ text: e.message })
    }
  } finally {
    if (version !== epoch) return
    waiting.value = false
    await nextTick()
    if (list.value) {
      if (!pending.value && (messages.value.at(-1)?.provider || messages.value.at(-1)?.records?.length)) {
        list.value.querySelector('.entry:last-of-type')?.scrollIntoView({ block: 'start' })
      } else list.value.scrollTop = list.value.scrollHeight
    }
  }
}
function openPreview() {
  restore()
  show('activityInfo', previewActivity.value, { readonly: true })
}
async function editCards() {
  const body = JSON.parse(pending.value.fields.layout)
  await run('cancel', { actionId: pending.value.actionId })
  dismiss()
  go('home')
  await nextTick()
  window.dispatchEvent(new CustomEvent('edit-dashboard', { detail: body }))
}
function visit(tool, id) {
  dismiss()
  if (tool === 'suggest') return openIssue(id)
  go(actions[tool][1])
}
function send() {
  if (!text.value.trim() || waiting.value || pending.value || clearing.value) return
  const utterance = text.value.trim()
  messages.value.push({ text: utterance, mine: true })
  text.value = ''
  run('agent', { utterance })
  nextTick(() => {
    if (list.value) list.value.scrollTop = list.value.scrollHeight
  })
}
function find(activityId) {
  focusWindow()
  open.value = true
  if (!waiting.value && !pending.value) return run('prepare-signup', { activityId })
}
defineExpose({ find })
</script>

<template>
  <div ref="dock" />
  <button v-if="target" class="primary floating" @click="focusWindow()"><Maximize2 />返回对话窗口</button>
  <button v-if="!open" class="primary floating" :aria-label="assistantName" @click="online ? (open = true) : show('login')">
    <Sparkles />{{ pending ? previewStatus : assistantName }}
  </button>
  <Teleport v-else :to="target || dock">
    <section
      class="assistant panel"
      :class="{ expanded, narrating: expanded && avatarOn }"
      :aria-label="assistantName"
      :style="{ '--accent': data.view.primary_color || '#087C72' }"
      @keydown.esc="expanded ? restore() : dismiss()"
    >
      <div class="bar">
        <h2><Sparkles />{{ assistantName }}</h2>
        <small v-if="expanded" class="user-name">{{ data.name }}</small>
        <div class="window-controls">
          <button v-if="expanded && data.avatarEnabled" class="expand toggle-avatar" role="switch" aria-label="数字人讲解"
            :aria-checked="avatarOn" :title="avatarOn ? '关闭数字人讲解' : '开启后朗读最近一条和后续回答'"
            @click="avatarOn = !avatarOn">
            <Video />数字人<span class="switch-track" />
          </button>
          <button v-if="expanded" class="expand" title="返回社区小窗，保留对话" @click="restore">
            <Minimize2 />返回小窗
          </button>
          <button
            v-else
            class="expand"
            title="在独立窗口中继续对话"
            aria-label="最大化，打开独立对话窗口"
            @click="maximize"
          >
            <Maximize2 />最大化
          </button>
          <button v-if="!expanded" :aria-label="'收起' + assistantName" @click="dismiss"><X /></button>
        </div>
      </div>
      <div class="conversation" ref="list" aria-live="polite" :inert="clearing">
        <AssistantShortcuts
          :key="!!messages.length"
          :folded="!!messages.length"
          :disabled="waiting || clearing || !!pending"
          @choose="chooseShortcut"
        />
        <div v-for="(m, i) in messages" :key="i" class="entry">
          <details v-if="m.trace" class="trace">
            <summary>查看执行步骤</summary>
            {{ m.trace }}
          </details>
          <div :class="['bubble', { mine: m.mine, received: m.objectId }]">
            <CircleCheck v-if="m.objectId" />{{ m.text }}
            <template v-if="m.objectId">
              <small>{{ actions[m.tool][2] }} #{{ m.objectId }} · {{ m.status }}</small>
              <button v-if="actions[m.tool][1]" @click="visit(m.tool, m.objectId)">
                {{ m.tool === 'prepare_signup' ? '查看我的报名' : '查看结果' }}<ArrowRight />
              </button>
            </template>
          </div>
          <details v-for="(body, title) in m.guides" :key="title" class="guide-source">
            <summary>操作指南 · {{ title }}</summary>
            <p>{{ body }}</p>
          </details>
          <article v-if="m.suggestion != null && i === messages.length - 1 && !pending" class="choice preference-card">
            <label
              >跨对话使用的偏好
              <textarea v-model="m.suggestion" rows="2" maxlength="240" aria-label="长期偏好" />
            </label>
            <small>保存到当前账号，清空对话后仍保留。请勿填写敏感信息。</small>
            <div class="actions">
              <button v-if="preference" :disabled="waiting" @click="run('preference', { preference: '' })">
                删除偏好
              </button>
              <button
                class="primary"
                :disabled="waiting || !m.suggestion.trim() || m.suggestion.length > 240"
                @click="run('preference', { preference: m.suggestion.trim() })"
              >
                确认保存
              </button>
            </div>
          </article>
          <h4 v-if="resultLabels[m.scope]">{{ resultLabels[m.scope] }}</h4>
          <article v-for="(record, index) in m.records" :key="index + record.id" class="choice record">
            <small>{{ record.label }} · #{{ record.id }}</small>
            <h3>{{ record.title }}</h3>
            <p v-if="record.detail">{{ record.detail }}</p>
            <button v-if="destinations[m.scope || m.tool]" @click="visitRecord(m.scope || m.tool, record)">
              {{ destinations[m.scope || m.tool][1] }} <ChevronRight />
            </button>
          </article>
          <article v-for="item in m.items" :key="item.activity.id" class="choice">
            <div class="row">
              <span class="tag">{{ activityLabel(item.activity.status) }}</span
              ><small>{{ item.signupStatus }}</small>
            </div>
            <h3>{{ item.activity.title }}</h3>
            <p>{{ item.activity.content }}</p>
            <dl>
              <dt>参与要求</dt>
              <dd>{{ item.activity.requirement }}</dd>
              <dt>活动安排</dt>
              <dd>{{ item.activity.arrangement }}</dd>
            </dl>
            <div class="row">
              <small>活动 #{{ item.activity.id }}</small>
              <button
                v-if="can('signup:add') && item.activity.status === recruitingStatus && item.signupStatus === '未报名'"
                :disabled="waiting || !!pending"
                @click="run('prepare-signup', { activityId: item.activity.id })"
              >
                预览报名 <ChevronRight />
              </button>
            </div>
          </article>
        </div>
        <article class="choice preview" v-if="pending">
          <details v-if="pending.trace" class="trace">
            <summary>查看执行步骤</summary>
            {{ pending.trace }}
          </details>
          <div class="row">
            <span class="tag">{{ previewStatus }}</span>
            <small v-if="seconds && !pending.retry">
              <Clock3 />{{ Math.floor(seconds / 60) }}:{{ String(seconds % 60).padStart(2, '0') }} 内有效
            </small>
          </div>
          <h3>{{ pending.fields.title }}</h3>
          <ActivityRoute v-if="pending.tool==='publish'" :key="pending.actionId" v-model="pending.route" @ready="pending.routeReady=$event" />
          <small><UserRound />{{ data.name }} · {{ data.username }}</small>
          <dl>
            <template v-for="(label, key) in labels" :key="key">
              <template v-if="pending.fields[key]"
                ><dt>{{ label }}</dt>
                <dd style="white-space: pre-wrap">{{ pending.fields[key] }}</dd></template
              >
            </template>
          </dl>
          <button v-if="previewActivity" @click="openPreview">查看活动图文与附件 <ChevronRight /></button>
          <p>{{ pending.error || (seconds ? '请核对以上内容，确认前不会提交。' : '本次预览已过期，请重新发起。') }}</p>
          <div class="actions">
            <button v-if="pending.tool === 'dashboard'" :disabled="waiting" @click="editCards">
              编辑条件
            </button>
            <button class="outline" :disabled="waiting" @click="run('cancel', { actionId: pending.actionId })">
              {{ pending.retry === 'cancel' ? '重试取消' : '取消' }}
            </button>
            <button
              class="primary"
              :disabled="waiting || (pending.tool==='publish'&&!pending.routeReady&&!pending.retry) || pending.retry === 'cancel' || (!seconds && !pending.retry)"
              @click="run('confirm', { actionId: pending.actionId,route:pending.tool==='publish'?pending.route:undefined })"
            >
              {{ pending.retry === 'confirm' ? '重试并核对回执' : actions[pending.tool][0] }}
            </button>
          </div>
        </article>
        <small v-if="waiting" role="status">{{ !pending ? '正在查询并核对社区数据…' : '正在核对信息…' }}</small>
      </div>
      <AvatarPlayer v-if="expanded && avatarOn" :playback-id="playbackId" :session="sessionId" :waiting="waiting" />
      <small v-if="sessionError" class="session-error" role="alert">{{ sessionError }}</small>
      <form class="actions" @submit.prevent="send">
        <input
          ref="input"
          aria-label="输入你的请求"
          v-model="text"
          maxlength="1000"
          :disabled="clearing || !!pending"
          :placeholder="pending ? '请先确认或取消上方操作' : '输入你的请求…'"
          required
        />
        <button type="submit" aria-label="发送" class="primary" :disabled="waiting || clearing || !!pending">
          <Send />
        </button>
        <button
          type="button"
          class="clear-chat"
          aria-label="清空对话"
          title="清空对话"
          :disabled="waiting || clearing"
          @click="clearConversation"
        >
          <Trash2 />
        </button>
      </form>
    </section>
  </Teleport>
</template>

<style scoped>
.assistant {
  display: flex;
  flex-direction: column;
  width: min(406px, 94vw);
  max-height: calc(100dvh - 60px);
  overflow: hidden;
}
.assistant .bar {
  background: linear-gradient(115deg, var(--soft), white);
  padding: 14px 19px;
  min-height: 58px;
}
.assistant form {
  border-top: 1px solid var(--line);
  flex-wrap: nowrap;
  gap: 8px;
}
.guide-source { margin:10px 0; font-size:14px; line-height:1.7 }
.guide-source summary { color:var(--accent) }
.guide-source p { padding:10px 14px; border-left:3px solid var(--accent); margin:6px 0; background:white }
.trace {
  margin: 9px 0;
  font-size: 13px;
  color: var(--muted);
}
.conversation {
  overflow: auto;
  overscroll-behavior: contain;
  padding: 17px;
  min-height: 0;
  max-height: 64dvh;
  font-size: 14px;
  overflow-wrap: anywhere;
}
summary {
  color: var(--muted);
  cursor: pointer;
  font-size: 13px;
}
.bubble {
  white-space: pre-wrap;
  border-radius: 13px 13px 13px 3px;
  width: fit-content;
  max-width: 92%;
  margin: 12px 0;
  padding: 10px 14px;
  background: #f1f5f5;
}
.mine {
  margin-left: auto;
  background: var(--accent);
  color: white;
  border-radius: 13px 13px 3px 13px;
}
.received {
  background: var(--soft);
  padding: 15px;
}
.received svg {
  vertical-align: middle;
  margin-right: 5px;
  color: var(--accent);
}
.received button,
.received small {
  margin-top: 8px;
}
.choice {
  margin-top: 12px;
  padding: 16px;
  border-radius: 13px;
  border: 1px solid var(--line);
  background: white;
}
.record button {
  margin-top: 8px;
  color: var(--accent);
}
.preview {
  border-color: var(--accent);
}
.choice h3 {
  margin: 9px 0 5px;
  font-size: 17px;
}
.choice small {
  display: flex;
  align-items: center;
  gap: 4px;
}
.choice small svg {
  width: 14px;
  height: 14px;
}
dl {
  display: grid;
  grid-template-columns: 4.5em minmax(0, 1fr);
  gap: 9px;
  margin: 13px 0;
  padding: 12px 0;
  border-top: 1px solid var(--line);
  border-bottom: 1px solid var(--line);
}
dt {
  color: var(--muted);
}
dd {
  margin: 0;
  white-space: pre-wrap;
}
.preview p {
  font-size: 13px;
}
.preview .actions {
  margin-top: 14px;
  justify-content: flex-end;
}
.assistant .bar {
  flex-wrap: nowrap;
  gap: 6px;
}
.window-controls {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-left: auto;
}
.window-controls button {
  min-height: 34px;
  padding: 6px;
  border-radius: 9px;
}
.window-controls .expand {
  background: white;
  border: 1px solid color-mix(in srgb, var(--accent) 25%, white);
  color: var(--accent);
  padding: 6px 10px;
  font-size: 13px;
  font-weight: 600;
  gap: 6px;
}
.window-controls .expand svg {
  width: 15px;
  height: 15px;
}
.window-controls button:hover {
  background: var(--soft);
}
.assistant.expanded {
  inset: 0;
  width: 100%;
  height: 100dvh;
  max-height: none;
  border: 0;
  border-radius: 0;
  background: linear-gradient(to bottom, var(--soft), white 45%);
  z-index: 12;
}
.expanded .bar {
  background: white;
  padding: 14px clamp(12px, 4vw, 50px);
}
.expanded .bar h2 {
  flex-shrink: 0;
}
.user-name {
  margin-left: 6px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--muted);
  font-size: 14px;
}
.expanded .conversation {
  flex: 1;
  max-height: none;
  padding: 24px max(16px, calc((100% - 780px) / 2));
  font-size: 16px;
}
.toggle-avatar[aria-checked="true"] { background:var(--soft) }
.switch-track { width:26px; height:15px; padding:2px; border-radius:10px; background:#86979b }
.switch-track::after { content:''; display:block; width:11px; height:11px; background:white; border-radius:50% }
[aria-checked="true"] .switch-track { background:var(--accent) }
[aria-checked="true"] .switch-track::after { transform:translateX(11px) }
@media (min-width:801px) and (min-height:491px) {
  .expanded.narrating .conversation {
    padding-right:max(calc((100% - 780px) / 2), clamp(180px,19vw,265px));
  }
}
@media (max-width:550px) {
  .expanded .user-name, .expanded .window-controls button svg { display:none }
  .expanded .bar { flex-wrap:nowrap; gap:4px }
  .expanded .window-controls .expand { padding-inline:6px; gap:4px; white-space:nowrap }
}
.expanded .bubble {
  max-width: 94%;
  padding: 14px 18px;
  line-height: 1.85;
}
.expanded .entry {
  margin-bottom: 20px;
}
.expanded form {
  align-self: center;
  width: min(780px, calc(100% - 28px));
  margin: 12px 0 max(20px, env(safe-area-inset-bottom));
  padding: 10px;
  background: white;
  border: 1px solid var(--line);
  border-radius: 18px;
  box-shadow: 0 4px 22px #163d3714;
}
.expanded form:focus-within {
  border-color: var(--accent);
}
.expanded form input {
  border: none;
  box-shadow: none;
  flex: 1;
  font-size: 16px;
  min-width: 0;
}
@media (max-width: 420px) {
  .assistant .bar {
    padding-inline: 12px;
  }
  .assistant .bar h2 {
    font-size: 16px;
  }
  .window-controls {
    gap: 3px;
  }
}
.clear-chat {
  align-self: flex-end;
  width: 32px;
  height: 32px;
  color: var(--muted);
  border-radius: 8px;
}
.clear-chat svg {
  width: 16px;
  height: 16px;
}
.clear-chat:hover:not(:disabled),
.clear-chat:focus-visible {
  background: #fff1f2;
  color: #bd3e49;
}
.session-error {
  color: #bd3e49;
  padding: 14px 16px;
  border-top: 1px solid var(--line);
  background: white;
}
.expanded .session-error {
  padding-inline: max(16px, calc((100% - 780px) / 2));
}
.preference-card textarea {
  display: block;
  width: 100%;
  margin-block: 8px;
  min-height: 66px;
  font-size: 14px;
}
.preference-card .actions {
  justify-content: flex-end;
  gap: 14px;
  margin-top: 10px;
}
</style>
