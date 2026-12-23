<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { ChevronRight, X } from 'lucide-vue-next'
import { can, confirmAction, dialog, openDiscussion, refreshId, request, stamp } from './store'
import UserAvatar from './UserAvatar.vue'

const props = defineProps({ id: { type: String, required: true }, source: String })
const emit = defineEmits(['close', 'changed'])
const modal = ref()
const result = ref(null)
const user = computed(() => result.value?.items[0])
const muted = computed(() => {
  const account = user.value
  return account?.state === '禁言中' ||
    (account?.state === '已拉黑' && new Date(account.muted_until).getTime() > Date.now())
})
const edit = reactive({ action: '禁言', hours: 1, reason: '', note: '', until: null })
const saving = ref(false)
const error = ref('')
let serial = 0

async function read() {
  const n = ++serial
  error.value = ''
  try {
    const next = await request('community/users?' + new URLSearchParams({ id: props.id }))
    if (n === serial) result.value = next
  } catch (e) {
    if (n === serial) error.value = e.message
  }
}
watch(refreshId, () => {
  if (user.value && !saving.value && !dialog.value && !edit.reason && !edit.note) read()
})
onMounted(() => {
  modal.value.showModal()
  read()
})
onBeforeUnmount(() => modal.value.close())
function close() {
  if (!saving.value) emit('close')
}
function visitTopic(id) {
  if (saving.value) return
  close()
  openDiscussion(id)
}
async function apply() {
  if (saving.value) return
  const u = user.value
  const { action, hours, until, reason } = edit
  const messages = {
    拉黑: '该用户仍可登录并查看信息，无法点赞、加入或退出、提交内容或修改设置。',
    禁言: '禁言期间无法发言、提交或跟进反馈、使用助手及修改公开资料，仍可加入圈子和测试活动。',
    解除拉黑: '解除拉黑后恢复操作权限，尚未到期的禁言仍然有效。',
    解除禁言: '解除禁言后，该用户可以恢复发言和修改公开资料。',
  }
  const details = {}
  if (action === '禁言') {
    if (hours) details.禁言时长 = hours === 168 ? '7 天' : hours + ' 小时'
    else details.截止时间 = until.replace('T', ' ')
  }
  details.处理原因 = reason
  const confirmed = await confirmAction({
    title: action + '确认',
    action,
    danger: action === '拉黑' || action === '禁言',
    user: u,
    message: messages[action],
    details,
  })
  if (!confirmed) return
  error.value = ''
  saving.value = true
  try {
    await request('community/users/' + encodeURIComponent(props.id), {
      ...edit,
      until: edit.hours || edit.action !== '禁言' ? null : edit.until + ':00',
      source: props.source,
      version: u.version,
    })
    edit.reason = edit.note = ''
    edit.action = action === '拉黑' ? '解除拉黑' : '禁言'
    emit('changed')
    await read()
  } catch (e) {
    error.value = e.message
  } finally {
    saving.value = false
  }
}
</script>
<template>
  <dialog
    ref="modal"
    class="admin-modal user-detail"
    aria-labelledby="user-detail-title"
    @cancel.prevent="close"
    @click.self="close"
  >
    <div class="bar">
      <h2 id="user-detail-title">用户详情</h2>
      <button type="button" aria-label="关闭" :disabled="saving" @click="close"><X /></button>
    </div>
    <div v-if="error" role="alert" class="error">
      {{ error }} <button :disabled="saving" @click="read">重新加载</button>
    </div>
    <template v-if="user">
      <div class="summary-row">
        <UserAvatar :version="user.avatar" :name="user.realname || user.login_name" />
        <div>
          <div class="name">
            <b>{{ user.realname || user.login_name }}</b>
            <span class="tag" :class="{ restricted: user.state !== '正常' }">{{ user.state }}</span>
          </div>
          <small>{{ user.login_name }} · 编号 {{ user.id }}</small>
        </div>
        <small class="joined">注册于 {{ stamp(user.create_time) }}</small>
        <p v-if="user.state !== '正常'" class="restriction">
          <template v-if="user.state === '禁言中'">禁言至 {{ stamp(user.muted_until) }} · {{ user.mute_reason }}</template>
          <template v-else>{{ user.block_reason }}</template>
        </p>
      </div>
      <div class="detail-body">
        <form v-if="can('users:manage')" class="fields" :inert="saving" @submit.prevent="apply">
          <h3>社区限制</h3>
          <div class="options">
            <label>处理方式
              <select v-model="edit.action">
                <option>禁言</option>
                <option v-if="muted">解除禁言</option>
                <option>{{ user.state === '已拉黑' ? '解除拉黑' : '拉黑' }}</option>
              </select>
            </label>
            <label v-if="edit.action === '禁言'">禁言时长
              <select v-model="edit.hours">
                <option :value="1">1 小时</option>
                <option :value="24">24 小时</option>
                <option :value="168">7 天</option>
                <option :value="0">自定义截止时间</option>
              </select>
            </label>
          </div>
          <label v-if="!edit.hours && edit.action === '禁言'">截止时间
            <input type="datetime-local" required v-model="edit.until" />
          </label>
          <label>处理原因（用户可见）<input required maxlength="200" v-model.trim="edit.reason" /></label>
          <label>内部备注<textarea rows="2" maxlength="500" v-model="edit.note" /></label>
          <button class="primary" :disabled="saving">{{ saving ? '处理中…' : '确认' + edit.action }}</button>
        </form>
        <div class="records">
          <section v-if="result.topics">
            <h3>相关讨论</h3>
            <button v-for="p in result.topics" :key="p.id" @click="visitTopic(p.id)">
              {{ p.title }} <ChevronRight aria-hidden="true" />
            </button>
            <small v-if="!result.topics.length">暂无相关讨论</small>
          </section>
          <section class="history">
            <h3>操作历史</h3>
            <article v-for="h in result.history" :key="h.id">
              <div class="row"><b>{{ h.operation }}</b><small>{{ stamp(h.started) }}</small></div>
              <small>{{ h.operator_name }} · {{ h.previous_state }} → {{ h.next_state }}</small>
              <p>{{ h.reason }}</p>
              <small v-if="h.note">内部备注 · {{ h.note }}</small>
              <small v-if="h.source">来源 · {{ h.source }}</small>
            </article>
            <small v-if="!result.history.length">暂无操作记录</small>
          </section>
        </div>
      </div>
    </template>
    <div v-else-if="!error" class="empty">{{ result ? '没有可管理的用户' : '正在加载用户详情…' }}</div>
  </dialog>
</template>

<style scoped>
.user-detail {
  --gutter: 24px;
  width: min(792px, 94vw);
  overscroll-behavior: contain;
  overflow-wrap: anywhere;
}
.summary-row {
  --avatar-size: 48px;
  display: grid;
  grid-template-columns: auto minmax(0, 1fr) auto;
  align-items: center;
  gap: 10px 14px;
  padding: 20px var(--gutter);
  border-bottom: 1px solid var(--line);
}
.name {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 18px;
}
.restricted {
  background: #fff0ee;
  color: #ac3540;
}
.restriction {
  grid-column: 2 / -1;
}
.detail-body {
  display: grid;
  grid-template-columns: 1fr 1fr;
}
.fields, .records {
  min-width: 0;
  padding: 20px var(--gutter) 24px;
}
.fields {
  border-right: 1px solid var(--line);
}
.options {
  display: flex;
  gap: 12px;
}
.options label {
  min-width: 0;
  flex: 1;
}
.options label + label {
  flex: 1.3;
}
.fields textarea {
  resize: vertical;
}
.fields button {
  align-self: flex-end;
}
.records {
  font-size: 14px;
}
.records:only-child {
  grid-column: 1 / -1;
}
.records h3 {
  margin-bottom: 10px;
}
.records section + section {
  border-top: 1px solid var(--line);
  padding-top: 18px;
  margin-top: 18px;
}
.records button {
  width: 100%;
  justify-content: space-between;
  padding-block: 5px;
  text-align: left;
}
.records button svg {
  width: 15px;
}
.history article + article {
  border-top: 1px dashed var(--line);
  padding-top: 12px;
  margin-top: 12px;
}
.history p {
  margin-top: 5px;
  color: inherit;
}
.error {
  padding: 12px var(--gutter);
  color: #ac3540;
  background: #fff4f3;
  font-size: 14px;
}
@media (max-width: 740px) {
  .user-detail {
    --gutter: 16px;
    width: min(480px, 94vw);
  }
  .summary-row {
    grid-template-columns: auto minmax(0, 1fr);
    padding-block: 16px;
    row-gap: 2px;
  }
  .joined {
    grid-column: 2;
  }
  .detail-body {
    grid-template-columns: minmax(0, 1fr);
  }
  .fields {
    border: 0;
    border-bottom: 1px solid var(--line);
    gap: 12px;
  }
  .fields button {
    align-self: stretch;
  }
}
</style>
