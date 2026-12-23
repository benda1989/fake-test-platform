<script setup>
import ActivityRoute from './ActivityRoute.vue'
import {routeFields,routeLabel} from './activityRoute'
import ActivitySchedule from './ActivitySchedule.vue'
import ActivityStatus from './ActivityStatus.vue'
import {
  publicActivity,
  manualStates,
  editPlan,
  planPayload,
  inWindow,
  mayEnter,
  mayExit,
  exitActivity,
  signupStates,
  enterTest,
  phase,
} from './activityPlan'
import MoreChoices from './MoreChoices.vue'
import PictureField from './PictureField.vue'
import EntryLogo from './EntryLogo.vue'
import UserAvatar from './UserAvatar.vue'
import { watch, ref, computed, reactive, onMounted, onBeforeUnmount, defineAsyncComponent } from 'vue'
import { X, RefreshCw, FileText, CircleHelp, TriangleAlert } from 'lucide-vue-next'
import RichTextViewer from './components/editor/RichTextViewer.vue'
import { openIssue } from './feedback'
import ProductPicker from './ProductPicker.vue'
import { editorFields, prepareEditors, richPayload, attachments } from './components/forms/richFields'
import { useFormDraft } from './components/forms/useFormDraft'
import {
  admin,
  activityLabel,
  canSubmitActivityFeedback,
  go,
  data as d,
  dialog,
  category,
  circle,
  online,
  pagination,
  busy,
  can,
  request,
  login,
  notice,
  toast,
  save,
} from './store'
const RichTextEditor = defineAsyncComponent(() => import('./components/editor/RichTextEditor.vue'))
const { kind: k, item: r = {}, extra = {} } = dialog.value
const registering = ref(k === 'login' && !admin && !!extra.register)
const registered = ref(false)
const captchaInput = ref()
const editing = !!r.id
if (k === 'activityInfo' && !admin) {
  watch(
    () => publicActivity(r),
    (visible) => {
      if (!visible) {
        dialog.value = null
        toast('活动已结束或撤下')
      }
    },
  )
}
const activityMode = Number(r.automatic) ? '自动' : r.status || '草稿'
const titles = {
  confirm: r.title,
  login: admin ? '登录管理后台' : '登录共创社区',
  post: editing ? '编辑帖子' : '发布讨论',
  circle: editing ? '编辑圈子' : '新建圈子',
  category: editing ? '编辑板块' : '新增板块',
  product: editing ? '编辑产品' : '新增产品',
  activity: editing ? '编辑测试活动' : '新建测试活动',
  activityStatus: '修改活动状态',
  activityInfo: '活动详情',
  progress: '更新参与状态',
  classify: '反馈分类',
}
const base = { id: r.id }
const catalogForm = {
  ...base,
  name: r.name,
  description: r.description,
  sort: r.sort_no ?? Math.min((pagination.value.total ?? 0) + 1, 999999),
  status: r.status ?? 1,
}
const f = reactive(
  {
    login: { username: '', password: '', captcha: '', checkKey: '' },
    post: {
      ...base,
      category: r.category_id || category.value || d.value.categories.find((c) => c.status)?.id,
      circle: r.circle_id || circle.value || null,
      title: r.title,
      content: r.content,
    },
    circle: {
      ...base,
      name: r.name,
      tag: r.product_tag,
      scene: r.scene,
      description: r.description,
      status: r.status ?? 1,
    },
    category: catalogForm,
    product: catalogForm,
    activity: {
      ...base,
      title: r.title,
      content: r.test_content,
      requirement: r.requirement,
      arrangement: r.arrangement,
      route: routeFields(r),
      plan: editPlan(r),
      status: activityMode,
    },
    activityStatus: { status: activityMode,route:routeFields(r) },
    progress: { status: r.participate_status, remark: r.remark },
    classify: { category: r.category_id || null, productCode: '', productVersion: '' },
  }[k] || {},
)
const captcha = ref('')
const error = ref('')
const modal = ref()
const signed = computed(() =>
  r.participation
    ? { participate_status: r.participation }
    : d.value.signups.find((s) => s.activity_id === r.id && s.user_id === d.value.username),
)
const fields = editorFields(k)
prepareEditors(f, fields, editing && ['post', 'activity'].includes(k) ? r : null)
const draftKey =
  !editing && ['post', 'activity'].includes(k) ? JSON.stringify([d.value.username, k, f.circle, extra.activity]) : null
const { pending, status: draftStatus, restore, discard } = useFormDraft(f, draftKey)
const uploading = reactive({})
const hasUpload = computed(() => Object.values(uploading).some(Boolean))
const statusUnchanged = computed(() => k === 'activityStatus' && f.status === activityMode)
const button = computed(
  () =>
    ({
      confirm: '确认' + r.action,
      login: registering.value ? '注册' : '登录',
      post: editing ? '保存修改' : '发布讨论',
      activityInfo:
        !extra.readonly &&
        (!online.value || can('signup:add')) &&
        !signed.value &&
        inWindow(r, 'recruit')
          ? '立即报名'
          : '',
      activity: !editing && f.status === '发布' ? '发布活动' : '保存活动',
      activityStatus: '确认修改',
    })[k] ?? '保存',
)
async function refresh() {
  f.checkKey = String(Date.now())
  f.captcha = ''
  captcha.value = ''
  const key = f.checkKey
  try {
    const image = (await request('sys/randomImage/' + key)).result
    if (key === f.checkKey) captcha.value = image
  } catch (e) {
    if (key === f.checkKey) error.value = e.message
  }
}
function switchAuth() {
  if (admin || busy.value) return
  registering.value = !registering.value
  registered.value = false
  error.value = ''
  f.password = f.captcha = f.checkKey = ''
  if (!registering.value) refresh()
}
onMounted(() => {
  modal.value.showModal()
  if (k === 'login' && !registering.value) refresh()
})
onBeforeUnmount(() => modal.value?.close())
const close = () => {
  if (!busy.value) dialog.value = null
}
async function submit() {
  if (busy.value || hasUpload.value || pending.value || !button.value || statusUnchanged.value) return
  if (k === 'activityStatus') {
    await save('activity/' + r.id + '/status', { status: f.status,acceptFallback:f.route.acceptFallback }, 'POST', '已更新活动状态')
    return
  }
  if (k === 'confirm') {
    dialog.value.accepted = true
    close()
    return
  }
  if (k === 'login') {
    busy.value = true
    error.value = ''
    try {
      if (registering.value) {
        const result = await request('community/public/register', { username: f.username, password: f.password })
        f.username = result.username
        registering.value = false
        registered.value = true
        await refresh()
        captchaInput.value?.focus()
      } else {
        await login(f)
      }
    } catch (e) {
      error.value = e.message
      if (!registering.value) await refresh()
    } finally {
      busy.value = false
    }
    return
  }
  const path =
    {
      progress: 'participation/' + r.id,
      classify: 'classify/' + r.id + '/' + f.category,
      activityInfo: 'signup/' + r.id,
    }[k] || k
  let body
  try {
    body = k === 'classify' ? {} : richPayload(k, f, fields)
    if (k === 'activity') body.plan = planPayload(f.plan)
  } catch (e) {
    toast(e.message)
    return
  }
  const ok = await save(
    path,
    body,
    'POST',
    k === 'activityInfo' ? '报名成功，请在「我的」下的「测试活动」中查看' : '已保存',
  )
  if (ok && draftKey) discard()
}
</script>
<template>
  <dialog
    ref="modal"
    aria-labelledby="dialog-title"
    :aria-describedby="k === 'confirm' ? 'confirm-content' : undefined"
    @cancel.prevent="close"
    @click.self="close"
    :class="{
      compact: k === 'login',
      composer: fields.length || k === 'activityInfo',
      confirmation: k === 'confirm',
      destructive: k === 'confirm' && r.danger,
      'admin-modal': admin,
    }"
  >
    <form @submit.prevent="submit">
      <div class="bar">
        <h2 id="dialog-title">
          <span v-if="k === 'confirm'" class="confirm-icon" aria-hidden="true">
            <TriangleAlert v-if="r.danger" /><CircleHelp v-else />
          </span>
          {{ registering ? '注册共创社区' : titles[k] }}
        </h2>
        <button type="button" @click="close" aria-label="关闭"><X /></button>
      </div>
      <div class="resume" v-if="pending">
        <FileText />
        <div>
          <b>有未提交的草稿</b><small>{{ pending.title || '未命名' }}</small>
        </div>
        <button type="button" @click="discard">丢弃草稿</button>
        <button type="button" class="outline" @click="restore">恢复草稿</button>
      </div>
      <div v-if="k === 'confirm'" id="confirm-content" class="fields">
        <div v-if="r.user" class="confirm-user">
          <UserAvatar :version="r.user.avatar" :name="r.user.realname || r.user.login_name" />
          <div>
            <b>{{ r.user.realname || r.user.login_name }}</b>
            <small
              >{{ r.user.login_name }}<template v-if="r.user.id"> · 编号 {{ r.user.id }}</template></small
            >
          </div>
        </div>
        <p>{{ r.message }}</p>
        <dl v-if="r.details" class="confirm-details">
          <div v-for="(value, label) in r.details" :key="label">
            <dt>{{ label }}</dt>
            <dd>{{ value }}</dd>
          </div>
        </dl>
      </div>
      <div v-else class="fields" :inert="!!pending">
        <ActivityStatus v-if="k === 'activityStatus'" :item="r" v-model="f.status" />
        <PictureField v-if="['activity', 'circle', 'category', 'product'].includes(k)" v-model="f.picture" :version="r.logo" />
        <template v-if="k === 'login'">
          <div v-if="registered" class="registered" role="status">注册成功，请输入图形验证码登录。</div>
          <label
            >账号<input v-model.trim="f.username" required autocomplete="username" placeholder="请输入账号"
              :readonly="busy" :aria-describedby="registering ? 'username-rule' : undefined" autocapitalize="none"
          /></label>
          <small v-if="registering" id="username-rule">3 至 48 位，以英文字母开头，可含数字、点、下划线和短横线。</small>
          <label
            >密码<input
              v-model="f.password"
              required
              :readonly="busy"
              :autocomplete="registering ? 'new-password' : 'current-password'"
              :aria-describedby="registering ? 'password-rule' : undefined"
              type="password"
              placeholder="请输入密码"
          /></label>
          <small v-if="registering" id="password-rule">8 至 64 位，需同时包含字母和数字。</small>
          <label v-else
            >图形验证码
            <div class="actions">
              <input ref="captchaInput" v-model.trim="f.captcha" required maxlength="4" placeholder="输入右侧字符" autocomplete="off" />
              <button type="button" :disabled="busy" @click="refresh" title="更换验证码">
                <img :src="captcha" v-if="captcha" alt="验证码" /><RefreshCw v-else />
              </button></div
          ></label>
          <div class="auth-links">
            <button type="button" v-if="!admin" :disabled="busy" @click="switchAuth">
              {{ registering ? '已有账号，去登录' : '没有账号？立即注册' }}
            </button>
            <button type="button" v-if="!registering" :disabled="busy" @click="go('forgot')">忘记密码</button>
          </div>
          <small v-if="!registering && !registered">演示账号 · {{ admin ? 'company_01 / admin_01' : 'user_a / user_b' }}</small>
          <span class="danger" role="alert" v-if="error">{{ error }}</span>
        </template>
        <template v-if="['circle', 'category', 'product'].includes(k)">
          <label>名称<input v-model.trim="f.name" required maxlength="50" /></label>
          <label>说明<textarea v-model="f.description" maxlength="200" /></label>
          <label v-if="k !== 'circle'"
            >顺序<input v-model.number="f.sort" type="number" min="1" max="999999" required
          /></label>
          <template v-else
            ><label>产品标签<input v-model="f.tag" maxlength="100" /></label
            ><label>使用场景<input v-model="f.scene" maxlength="100" /></label
          ></template>
          <label
            >状态<select v-model="f.status">
              <option :value="1">启用</option>
              <option :value="0">停用</option>
            </select></label
          >
        </template>
        <template v-if="['post', 'activity'].includes(k)">
          <label>标题<input v-model="f.title" placeholder="用一句话概括" required maxlength="100" /></label>
        </template>
        <div v-if="['post', 'classify'].includes(k)" :class="{ properties: k !== 'classify' }">
          <label
            >板块<select v-model="f.category" required>
              <option v-for="c in d.categories.filter((x) => x.status)" :key="c.id" :value="c.id">{{ c.name }}</option>
            </select></label
          >
          <label v-if="k === 'post'"
            >可见范围<select v-model="f.circle">
              <option :value="null">公开讨论</option>
              <option
                v-for="c in d.circles.filter((x) => x.status && (x.joined || can('post:moderate')))"
                :key="c.id"
                :value="c.id"
              >
                {{ c.name }} · 圈内讨论
              </option>
            </select></label
          >
        </div>
        <template v-if="k === 'classify' && r.product_ref && !r.product_code">
          <p>待核对的原产品 · {{ r.product_ref }}</p>
          <ProductPicker v-model:code="f.productCode" v-model:version="f.productVersion" />
          <button
            type="button"
            class="outline"
            :disabled="busy || !f.productCode"
            @click="
              save(
                'issue/' + r.id + '/product',
                { productCode: f.productCode, productVersion: f.productVersion },
                'POST',
                '已确认产品映射',
              )
            "
          >
            单独确认产品映射
          </button>
        </template>
        <MoreChoices v-if="k === 'post'" kind="circles" :joined="!can('post:moderate')" @select="f.circle = $event" />
        <MoreChoices v-if="['post', 'classify'].includes(k)" kind="categories" @select="f.category = $event" />
        <ActivityRoute v-if="k==='activity'||(k==='activityStatus'&&!['草稿','结束'].includes(f.status))" v-model="f.route" :row="r" :readonly="k==='activityStatus'"/>
        <ActivitySchedule v-if="k === 'activity'" :plan="f.plan" @toggle="f.status = $event ? '自动' : '草稿'" />
        <template v-if="k === 'activityInfo'">
          <h2><EntryLogo kind="activities" :item="r" />{{ r.title }}</h2>
          <p v-if="routeLabel(r)">{{routeLabel(r)}}</p>
          <span class="tag">{{ activityLabel(phase(r)) }}</span>
          <span v-if="signed" class="tag">{{ signed.participate_status }}</span>
          <ActivitySchedule :row="r" />
          <button
            v-if="!admin && !extra.readonly && mayExit(r)"
            type="button"
            class="danger"
            :disabled="busy"
            @click="exitActivity(r)"
          >
            退出
          </button>
          <button v-if="!extra.readonly && mayEnter(r)" type="button" class="primary" @click="enterTest(r.id)">
            进入测试网站
          </button>
          <div
            v-for="[name, content, html, files] in [
              ['测试内容', r.test_content, r.content_html, attachments(r)],
              ['参与要求', r.requirement, r.requirement_html],
              ['测试安排', r.arrangement, r.arrangement_html],
            ]"
            :key="name"
          >
            <b>{{ name }}</b>
            <RichTextViewer :html="html" :text="content" :attachments="files" />
          </div>
          <button
            v-if="!extra.readonly && canSubmitActivityFeedback(signed?.participate_status) && inWindow(r, 'feedback')"
            class="outline"
            type="button"
            @click="openIssue('new', r.id)"
          >
            {{ r.recruit_start ? '发布问题或建议' : '提交测试反馈' }}
          </button>
        </template>
        <template v-if="k === 'progress'">
          <h3>{{ r.title }} · {{ r.applicant }}</h3>
          <label
            >参与状态<select v-model="f.status">
              <option v-for="s in signupStates" :key="s">{{ s }}</option>
            </select></label
          >
          <label>备注<input v-model="f.remark" maxlength="200" /></label>
        </template>
        <div v-for="field in fields" :key="field.key" class="editor-field">
          <div class="row">
            <b>{{ field.label }}</b>
          </div>
          <RichTextEditor
            v-if="field.compact"
            v-model="f[field.key + 'Html']"
            compact
            :limit="field.limit"
            :label="field.label"
            @uploading="uploading[field.key] = $event"
          />
          <RichTextEditor
            v-else
            v-model="f.contentHtml"
            v-model:attachments="f.attachmentIds"
            :limit="field.limit"
            :label="field.label"
            @uploading="uploading[field.key] = $event"
          />
        </div>
        <label v-if="k === 'activity'"
          >状态<select v-model="f.status">
            <option v-for="s in f.plan.enabled ? ['自动', ...manualStates] : manualStates" :value="s" :key="s">
              {{ s === '自动' ? '按计划自动切换' : s }}
            </option>
          </select></label
        >
        <small v-if="k === 'activity'">{{
          f.status === '自动'
            ? '招募前显示草稿，随后自动切换为招募中、待测试、进行中和结束。'
            : f.status === '草稿'
              ? '草稿在前台隐藏，保存后不会自动发布。'
              : f.plan.enabled
                ? '手动状态会暂停自动切换，报名、测试和反馈仍受计划时间限制。'
                : '当前为手动状态。'
        }}</small>
      </div>
      <div v-if="button" class="foot actions">
        <small v-if="hasUpload || draftStatus" role="status">{{ hasUpload ? '正在上传文件…' : draftStatus }}</small>
        <button type="button" :class="{ outline: admin }" :autofocus="k === 'confirm'" @click="close">取消</button>
        <button class="primary" :disabled="busy || hasUpload || !!pending || statusUnchanged">
          {{ busy ? '提交中…' : button }}
        </button>
      </div>
      <div v-if="notice && k !== 'confirm'" class="inline-error" role="alert">{{ notice }}</div>
    </form>
  </dialog>
</template>
<style scoped>
.auth-links {
  display: flex;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
}
.compact .fields label + small {
  margin-top: -10px;
}
.registered {
  padding: 9px 12px;
  border-radius: 9px;
  background: var(--soft);
  color: var(--accent);
}
dialog.admin-modal .foot {
  gap: 12px;
}
dialog.confirmation {
  width: min(452px, calc(100vw - 28px));
  overscroll-behavior: contain;
}
.confirm-icon {
  display: grid;
  place-items: center;
  width: 32px;
  height: 32px;
  background: var(--soft);
  border-radius: 50%;
}
.destructive .confirm-icon {
  background: #fff0ee;
}
.destructive .confirm-icon svg {
  color: #bd3741;
}
.destructive .primary {
  --accent: #bd3741;
}
#confirm-content {
  overflow-wrap: anywhere;
  padding: 20px 24px;
}
#confirm-content p {
  color: #354f53;
  font-size: 15px;
}
.confirm-user {
  --avatar-size: 42px;
  display: flex;
  align-items: center;
  gap: 12px;
  font-size: 16px;
}
.confirm-user small {
  margin: 0;
}
.confirm-details {
  margin: 0;
  background: #f5f8f8;
  padding: 12px 14px;
  border-radius: 9px;
}
.confirm-details > div {
  display: flex;
  gap: 14px;
}
.confirm-details > div + div {
  margin-top: 8px;
}
.confirm-details dt {
  flex: none;
  color: var(--muted);
}
.confirm-details dd {
  margin: 0;
  white-space: pre-wrap;
}
dialog.composer {
  width: min(740px, 94vw);
  scroll-padding: 78px 0 88px;
}
.composer .bar,
.composer .foot {
  z-index: 3;
}
.properties {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
}
.properties > label {
  min-width: 0;
  grid-template-columns: minmax(0, 1fr);
}
.editor-field .row {
  min-height: 22px;
  margin-bottom: 7px;
}
.editor-field button:disabled {
  cursor: default;
}
.editor-field button svg {
  width: 16px;
}
.resume {
  margin: 18px 25px 0;
  padding: 14px;
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  border-radius: 10px;
  background: var(--soft);
}
.resume > div {
  flex: 1;
  min-width: 9em;
  overflow-wrap: anywhere;
}
.resume small {
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.fields[inert] {
  opacity: 0.45;
}
.foot small {
  flex: 1;
  margin: 0;
  font-size: 12px;
}
@media (max-width: 560px) {
  dialog.admin-modal .foot,
  #confirm-content {
    padding: 14px 16px;
  }
  .admin-modal .fields {
    padding: 16px;
  }
  .composer .fields {
    padding: 16px 14px;
    gap: 13px;
  }
  .properties {
    grid-template-columns: minmax(0, 1fr);
    gap: 12px;
  }
  .resume {
    margin: 12px 14px 0;
    justify-content: flex-end;
  }
  .resume > div {
    flex-basis: 80%;
  }
  .composer .foot {
    flex-wrap: nowrap;
    gap: 14px;
    padding: 12px 14px;
  }
}
</style>
