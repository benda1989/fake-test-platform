<script setup>
import UserAvatar from './UserAvatar.vue'
import { computed, ref, reactive, watch, nextTick } from 'vue'
import RichTextEditor from './components/editor/RichTextEditor.vue'
import RichTextViewer from './components/editor/RichTextViewer.vue'
import { attachments, richPayload } from './components/forms/richFields'
import { useFormDraft } from './components/forms/useFormDraft'
import {
  historyWindow,
  windowPage,
  data,
  admin,
  can,
  load,
  request,
  toast,
  stamp,
  statuses,
  confirmAction,
} from './store'
import { ticket as item, results, removed, list, submitter } from './feedback'

const company = computed(() => admin && item.value?.allowed?.includes('feedback:reply'))
const manager = computed(() => admin && item.value?.allowed?.includes('feedback:append'))
const correct = computed(() => admin && item.value?.allowed?.includes('feedback:correct'))
const mayConfirm = computed(
  // List rows arrive before the full detail and do not carry the contribution revision.
  () =>
    admin &&
    item.value?.honor_version != null &&
    item.value.allowed?.includes('feedback:honor') &&
    data.value.username !== item.value.create_by,
)
const reason = ref(''),
  helpful = ref(false)
async function contribution() {
  if (!mayConfirm.value || busy.value) return
  const row = item.value
  if (
    row.helpful &&
    !(await confirmAction({
      title: '撤销贡献确认',
      action: '撤销',
      danger: true,
      message: '该反馈将不再计入经验和成就，原因将展示给提交人。',
    }))
  )
    return
  busy.value = true
  try {
    await request('community/honors/feedback/' + row.id, {
      active: !row.helpful,
      reason: reason.value,
      revision: row.honor_version,
    })
    reason.value = ''
    helpful.value = false
    await load()
    toast('已更新贡献记录')
  } catch (e) {
    toast(e.message)
  } finally {
    busy.value = false
  }
}
const owner = !admin && can('feedback:followup') && data.value.username === item.value.create_by
const closed = computed(() => item.value.status === '已关闭')
const actions = computed(() => {
  if (closed.value) return correct.value ? ['状态更正'] : []
  if (owner) return ['补充信息', '继续追问']
  const replies = company.value ? (item.value.status === '已解决' ? ['公司回复'] : ['公司回复', '请求补充']) : []
  return [...replies, ...(manager.value ? ['管理补充'] : []), ...(correct.value ? ['状态更正'] : [])]
})
const currentVersion = computed(() => item.value?.last?.id || 0)
const initial = () => ({
  action: actions.value[0],
  status: closed.value ? '' : item.value.status,
  contentHtml: '',
  attachmentIds: [],
  lastHistoryId: currentVersion.value,
})
const f = reactive(initial())
const { pending, status, discard, restore } = useFormDraft(
  f,
  JSON.stringify([data.value.username, 'feedback', item.value.id, admin]),
)
const isCorrection = computed(() => f.action === '状态更正')
const label = computed(() =>
  isCorrection.value ? '更正原因' : company.value ? '回复内容' : owner ? '跟进内容' : '补充内容',
)
const submitLabel = computed(
  () =>
    ({ 状态更正: '确认更正', 管理补充: '追加补充记录', 公司回复: '回复并更新', 请求补充: '发送补充请求' })[f.action] ||
    '发送跟进',
)
const busy = ref(false),
  uploading = ref(false),
  error = ref('')
const changed = computed(() => f.lastHistoryId !== currentVersion.value)
const allowed = computed(() =>
  isCorrection.value
    ? statuses.filter((s) => s !== item.value.status)
    : statuses.slice(statuses.indexOf(item.value.status)),
)
function choose(action) {
  f.action = action
  f.status = isCorrection.value ? '' : item.value.status
}
function review() {
  f.lastHistoryId = currentVersion.value
  if (!actions.value.includes(f.action)) f.action = actions.value[0]
  f.status = isCorrection.value ? '' : item.value.status
  error.value = ''
}
watch(currentVersion, () => {
  if (!busy.value && !pending.value && !f.contentHtml && !f.attachmentIds.length) review()
})
async function submit() {
  if (busy.value || uploading.value || pending.value || changed.value || !actions.value.includes(f.action)) return
  const id = item.value.id
  error.value = ''
  try {
    const body = richPayload('detail', f, [{ key: 'content', label: label.value, limit: 500 }])
    if (f.action === '公司回复' && helpful.value && mayConfirm.value && !item.value.helpful)
      Object.assign(body, { helpful: true, honorVersion: item.value.honor_version })
    if (f.action !== '公司回复' && !isCorrection.value) delete body.status
    if (isCorrection.value) {
      const confirmed = await confirmAction({
        title: '更正反馈状态',
        action: '更正',
        message: `将 #${id}「${item.value.title}」从${item.value.status}更正为${f.status}。更正原因将向提交人展示。`,
        details: { 更正原因: body.remark },
      })
      if (!confirmed) return
    }
    busy.value = true
    const inResults = results.value.some((i) => i.id === id)
    await request('community/feedback/' + id + (owner ? '/followup' : isCorrection.value ? '/correct' : ''), body)
    discard()
    helpful.value = false
    f.contentHtml = ''
    f.attachmentIds = []
    try {
      await load()
      if (item.value?.id !== id) return
      Object.assign(f, initial())
      await nextTick()
      discard()
      removed.value = inResults && !results.value.some((i) => i.id === id)
      toast('处理记录已追加')
    } catch {
      error.value = '已提交，请刷新查看最新时间线'
    }
  } catch (e) {
    error.value = e.message
    if ([403, 409].includes(e.status)) await load().catch(() => (error.value = '记录已更新，请刷新核对时间线'))
  } finally {
    busy.value = false
  }
}
</script>
<template>
  <article class="panel fields detail">
    <div class="row">
      <b>#{{ item.id }} · {{ item.type }}</b
      ><span class="tag"
        >{{ item.status }} · {{ item.next_actor === '无需动作' ? '无需动作' : '待' + item.next_actor + '处理' }}</span
      >
    </div>
    <h1>{{ item.title }}</h1>
    <small class="record-title">
      <UserAvatar v-if="admin" :version="item.avatar" :name="item.author" />
      {{
        [
          admin ? submitter(item) : item.create_by,
          stamp(item.create_time),
          item.category,
          item.productLabel,
          item.activity,
        ]
          .filter(Boolean)
          .join(' · ')
      }}</small
    >
    <RichTextViewer :html="item.content_html" :text="item.content" :attachments="attachments(item)" />
    <p v-if="item.honor_version">
      <b>{{ item.helpful ? '已确认有帮助' : '已撤销贡献确认' }}</b> · {{ item.honor_reason }}
    </p>
    <details v-if="mayConfirm">
      <summary>贡献确认与撤销</summary>
      <form @submit.prevent="contribution">
        <label>原因（提交人可见）<input v-model.trim="reason" required maxlength="500" /></label>
        <button :disabled="busy || !reason">{{ item.helpful ? '撤销确认' : '确认有帮助' }}</button>
      </form>
    </details>
    <h2>处理时间线</h2>
    <section class="timeline">
      <button v-if="historyWindow.cursor" @click="windowPage('history', historyWindow.page + 1, '', true)">
        加载更早记录
      </button>
      <div v-for="h in item.events" :key="h.id">
        <b
          >{{ h.action }} · {{ h.from_status && h.from_status !== h.to_status ? h.from_status + ' → ' : ''
          }}{{ h.to_status }}</b
        >
        <small class="record-title">
          <UserAvatar v-if="admin" :version="h.avatar" :name="h.handler_name" />
          {{ stamp(h.handle_time) }} · {{ h.handler_name || h.handler }}
        </small>
        <RichTextViewer :text="h.reply_content" :html="h.content_html" :attachments="attachments(h)" />
      </div>
      <p v-if="!item.events.length">暂无处理记录</p>
    </section>
    <div v-if="removed" class="row">更新后的反馈已不符合原筛选条件 <button @click="list()">查看全部</button></div>
    <p v-if="closed">该反馈已关闭。如需继续处理，请联系管理员更正状态。</p>
    <div v-if="pending && actions.length" class="resume">
      <b>有未提交的草稿</b><button @click="discard">丢弃草稿</button><button @click="restore">恢复草稿</button>
    </div>
    <form v-if="actions.length && !pending" @submit.prevent="submit" :inert="busy">
      <div class="row">
        <div class="actions">
          <button
            type="button"
            v-for="a in actions"
            :key="a"
            :class="f.action === a ? 'outline' : ''"
            :aria-pressed="f.action === a"
            @click="choose(a)"
            :disabled="uploading"
          >
            {{ a }}
          </button>
        </div>
        <label v-if="isCorrection || f.action === '公司回复'"
          >{{ isCorrection ? '目标状态' : '处理进度' }}
          <select required v-model="f.status">
            <option v-if="isCorrection" value="" disabled>选择其他状态</option>
            <option v-for="s in allowed" :key="s">{{ s }}</option>
          </select>
        </label>
      </div>
      <p v-if="isCorrection">
        #{{ item.id }} {{ item.title }} · 当前为{{ item.status }}，更正原因向提交人公开。保留原状态请使用追加补充。
      </p>
      <label class="honor-check" v-if="mayConfirm && !item.helpful && f.action === '公司回复'"
        ><input type="checkbox" v-model="helpful" />确认有帮助，以回复说明贡献</label
      >
      <b>{{ label }}</b>
      <RichTextEditor
        :key="label"
        v-model="f.contentHtml"
        v-model:attachments="f.attachmentIds"
        :label="label"
        :limit="500"
        @uploading="uploading = $event"
      />
      <div class="row" v-if="changed" role="alert">
        处理记录已更新，请核对最新时间线。<button type="button" @click="review">已核对，继续编辑</button>
      </div>
      <div class="foot">
        <small>{{ uploading ? '正在上传文件…' : status }}</small
        ><button class="primary" :disabled="busy || uploading || changed">
          {{ submitLabel }}
        </button>
      </div>
    </form>
    <p v-if="error && !changed" class="danger" role="alert">{{ error }}</p>
  </article>
</template>
<style scoped>
.record-title {
  --avatar-size: 22px;
}
h1 {
  font-size: 24px;
}
form {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 12px;
}
form label {
  min-width: 135px;
}
.timeline > div {
  position: relative;
  padding: 0 0 22px 18px;
}
.timeline > div::before {
  content: '';
  position: absolute;
  left: -6px;
  top: 6px;
  height: 10px;
  width: 10px;
  border-radius: 50%;
  background: var(--accent);
}
.timeline {
  padding: 20px;
}
</style>
<style scoped>
.detail.fields label.honor-check {display:flex;align-items:center;gap:8px}
.honor-check input[type=checkbox] {width:16px;height:16px;accent-color:var(--accent)}
.detail summary {cursor:pointer;color:var(--accent)}
</style>
