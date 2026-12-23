<script setup>
import PeoplePager from './PeoplePager.vue'
import ScopeGroups from './ScopeGroups.vue'
import ScopeEditor from './ScopeEditor.vue'
import { describeScope } from './scope'
import UserAvatar from './UserAvatar.vue'
import { computed, ref, reactive, watch } from 'vue'
import {
  section,
  can,
  request,
  go,
  data,
  toast,
  load,
  refreshId,
  stamp,
  confirmAction,
  searchPlaceholder,
} from './store'
import { Search, ArrowLeft } from 'lucide-vue-next'
const { area } = defineProps({ area: String })
const staff = area === 'staff'
const key = section.value.split('/')[1] || ''
const create = key === 'new'
const noun = staff ? '人员' : '角色'
const state = ref(),
  form = ref(),
  error = ref(''),
  busy = ref(false)
const query = reactive({ keyword: '', role: '', enabled: '', page: 1, size: 20 })
const editable = computed(() =>
  staff
    ? can('staff:edit')
    : can('roles:edit') &&
      !form.value?.builtin &&
      (create || state.value?.roles.find((r) => r.id === key)?.allowed) &&
      !state.value?.mine?.includes(key),
)
const assign = computed(() => staff && can('staff:assign') && key !== data.value.profile.id)
let seq = 0
async function read() {
  const n = ++seq
  error.value = ''
  try {
    const result = await request(
      'community/access/' + area + '?' + new URLSearchParams({ ...query, id: create ? '' : key }),
    )
    if (n !== seq) return
    if (staff && !key && query.page !== result.page) query.page = result.page
    state.value = result
    form.value = {
      name: '',
      login: '',
      password: '',
      code: '',
      rights: [],
      roles: [],
      ...structuredClone(result.detail || {}),
      scope: structuredClone(result.detail?.scope || { mode: '', fallback: false, rules: [] }),
      enabled: result.detail?.enabled !== 0,
    }
  } catch (e) {
    if (n === seq) error.value = e.message
  }
}
watch(
  () => [query.keyword, query.role, query.enabled, query.size],
  () => (query.page = 1),
)
// 编辑页按路由和权限重新挂载，导航时返回的全局刷新不能再初始化表单。
if (key) {
  read()
} else {
  watch(
    [query, refreshId],
    (_, __, cleanup) => {
      ++seq
      const timer = setTimeout(read, 120)
      cleanup(() => clearTimeout(timer))
    },
    { immediate: true },
  )
}
const name = (id) => state.value.roles.find((r) => r.id === id)?.name || id
const label = (r) => state.value.labels[r] || r
const pageKeys = computed(() => Object.keys(state.value.pages))
const describe = (rights) => rights.map(label).join('、') || '无'
const effective = computed(() => {
  if (!form.value.enabled) return []
  const entries = staff
    ? can('staff:assign')
      ? state.value.roles.filter((r) => r.enabled && form.value.roles.includes(r.id)).flatMap((r) => r.rights)
      : form.value.rights
    : form.value.rights
  return [...new Set(entries)].filter((k) => !['portal:view', 'ai:chat', 'access:delegate'].includes(k))
})
const previous = computed(() =>
  state.value.detail?.enabled
    ? state.value.detail.rights.filter((k) => !['portal:view', 'ai:chat', 'access:delegate'].includes(k))
    : [],
)
const assignedScopes = computed(() =>
  staff && assign.value && form.value.enabled
    ? state.value.roles.filter((r) => r.enabled && r.scope && form.value.roles.includes(r.id))
    : [],
)
const scopeSummary = (r) =>
  r.name +
  ' · ' +
  describe(r.rights.filter((k) => k === 'issues:view' || state.value.pages.issues.includes(k))) +
  ' · ' +
  describeScope(r.scope, state.value)
watch(
  () => form.value?.rights?.includes('issues:view'),
  (on) => {
    if (!on && form.value && !staff) form.value.scope = { mode: '', fallback: false, rules: [] }
  },
)
const delta = computed(() => ({
  ...(!staff && form.value.rights.includes('issues:view')
    ? { 反馈范围: describeScope(form.value.scope, state.value) }
    : {}),
  ...(assignedScopes.value.length ? { 反馈授权: assignedScopes.value.map(scopeSummary).join('；') } : {}),
  增加: describe(effective.value.filter((k) => !previous.value.includes(k))),
  移除: describe(previous.value.filter((k) => !effective.value.includes(k))),
}))
async function changePage(page, input) {
  const checked = input.checked
  const actions = state.value.pages[page]
  if (!checked && actions.some((a) => form.value.rights.includes(a))) {
    input.checked = true
    const confirmed = await confirmAction({
      title: '取消查看权限',
      action: '清除',
      danger: true,
      message: `取消查看「${label(page + ':view')}」将同时清除此页面的操作权限。`,
    })
    if (!confirmed) return
  }
  form.value.rights = checked
    ? [...form.value.rights, page + ':view']
    : form.value.rights.filter((a) => a !== page + ':view' && !actions.includes(a))
}
const permitted = (k) =>
  can('access:delegate') || (k !== 'issues:view' && !state.value.pages.issues.includes(k) && can(k))
const all = computed(() => pageKeys.value.filter((k) => permitted(k + ':view')))
const selected = computed(() => all.value.filter((k) => form.value.rights.includes(k + ':view')).length)
async function toggleAll(e) {
  const checked = e.target.checked
  if (!checked) {
    e.target.checked = true
    const confirmed = await confirmAction({
      title: '清除全部权限',
      action: '清除',
      danger: true,
      message: '将清除该角色的所有页面及操作权限。保存角色后生效。',
    })
    if (!confirmed) return
  }
  form.value.rights = checked ? [...new Set([...form.value.rights, ...all.value.map((k) => k + ':view')])] : []
}
function audit(value) {
  const row = typeof value === 'string' ? JSON.parse(value) : value
  if (!row) return '无'
  return [
    row.name,
    row.enabled ? '启用' : '停用',
    row.description,
    row.roles?.map(name).join('、'),
    describe(row.rights || []),
    row.scope && describeScope(row.scope, state.value),
  ]
    .filter(Boolean)
    .join(' · ')
}
async function save(remove = false) {
  if (busy.value) return
  const confirmed = await confirmAction({
    title: remove ? '删除角色' : '保存' + noun,
    action: remove ? '删除' : '保存',
    danger: remove,
    message: remove
      ? `确定要删除角色「${form.value.name}」吗？`
      : `保存${noun}「${form.value.name}」的设置，影响 ${staff ? 1 : form.value.members || 0} 人。`,
    details: remove ? null : delta.value,
  })
  if (!confirmed) return
  busy.value = true
  try {
    const { name, login, password, code, description, roles, rights, enabled, id } = form.value
    await request('community/access/' + area, {
      name,
      login,
      password,
      code,
      description,
      roles,
      rights,
      enabled,
      id,
      remove,
      scope: !staff && rights?.includes('issues:view') ? form.value.scope : null,
      version: state.value.version,
    })
    toast(remove ? '角色已删除' : '已保存' + noun)
    go(area)
    await load()
  } catch (e) {
    error.value = e.message
    toast(e.message)
  } finally {
    busy.value = false
  }
}
</script>
<template>
  <div class="admin-edit">
    <div class="panel bar" v-if="error">{{ error }}<button @click="read">重新加载</button></div>
    <div v-if="!state && !error" class="empty">正在读取…</div>
    <template v-if="state">
      <section v-if="!key" class="panel">
        <ScopeGroups
          v-if="!staff && can('roles:edit') && can('access:delegate')"
          :state="state"
          @reload="read"
        />
        <div v-if="staff" class="management-tools staff">
          <label class="search">
            <Search />
            <input
              :placeholder="searchPlaceholder"
              aria-label="搜索姓名或账号"
              v-model="query.keyword"
              type="search"
            />
          </label>
          <select aria-label="筛选角色" v-model="query.role">
            <option value="">全部角色</option>
            <option v-for="r in state.roles" :key="r.id" :value="r.id">{{ r.name }}</option>
          </select>
          <select aria-label="筛选状态" v-model="query.enabled">
            <option value="">全部状态</option>
            <option value="1">启用</option>
            <option value="0">停用</option>
          </select>
        </div>
        <div class="admin-entry" v-for="item in staff ? state.items : state.roles" :key="item.id">
          <div class="record-title">
            <UserAvatar v-if="staff" :version="item.avatar" :name="item.name" />
            <div>
              <h3>{{ item.name }} <small v-if="item.builtin">内置</small></h3>
              <small>{{ staff ? item.login : item.code.replace(/^gg_custom_/, '') }}</small>
            </div>
          </div>
          <span>{{
            staff
              ? item.roles.map(name).join('、') || '未分配角色'
              : item.members + ' 人 · ' + (item.description || '暂无说明')
          }}</span>
          <span class="tag">{{ item.enabled ? '启用' : '停用' }}</span>
          <button class="outline" @click="go(area + '/' + item.id)">{{ noun }}详情</button>
        </div>
        <div class="empty" v-if="staff && !state.total">没有符合条件的人员</div>
        <PeoplePager v-if="staff" v-model:page="query.page" v-model:size="query.size" :total="state.total" />
      </section>
      <form v-else @submit.prevent="save()">
        <div class="bar panel">
          <button type="button" @click="go(area)"><ArrowLeft />返回列表</button>
          <h2>{{ create ? '新增' + noun : form.name }}</h2>
        </div>
        <section class="panel fields">
          <div class="admin-grid">
            <label
              >{{ staff ? '人员姓名' : '角色名称'
              }}<input v-model="form.name" required maxlength="32" :disabled="!editable"
            /></label>
            <template v-if="staff">
              <label>登录账号<input v-model="form.login" required autocomplete="off" :disabled="!create" /></label>
              <label v-if="create"
                >初始密码<input
                  type="password"
                  required
                  minlength="8"
                  autocomplete="new-password"
                  v-model="form.password"
              /></label>
            </template>
            <template v-else>
              <label>角色编码<input v-model="form.code" required :disabled="!create" /></label>
              <label>说明<input maxlength="240" v-model="form.description" :disabled="!editable" /></label>
            </template>
          </div>
          <label class="check"
            ><input type="checkbox" v-model="form.enabled" :disabled="staff ? !assign : !editable" />{{
              staff ? '启用后台访问' : '启用角色'
            }}</label
          >
          <template v-if="staff">
            <h3>分配角色</h3>
            <div class="checks">
              <label class="check" v-for="r in state.roles"
                ><input type="checkbox" v-model="form.roles" :value="r.id" :disabled="!assign || !r.allowed" />{{
                  r.name
                }}{{ r.enabled === 0 ? '（已停用）' : '' }}</label
              >
            </div>
            <template v-if="assignedScopes.length"
              ><h3>有效反馈范围</h3>
              <small v-if="assignedScopes.some((r) => r.scope.mode === 'all')" class="danger"
                >存在全部反馈授权。取消对应角色可预览剩余权限。</small
              >
              <p v-for="r in assignedScopes" :key="r.id">{{ scopeSummary(r) }}</p></template
            >
            <h3>有效菜单</h3>
            <p>{{ describe(effective.filter((r) => r.endsWith(':view'))) }}</p>
          </template>
          <template v-else>
            <label class="check"
              ><input
                type="checkbox"
                :disabled="!editable || !all.length"
                :checked="all.length > 0 && selected === all.length"
                :indeterminate="selected > 0 && selected < all.length"
                @change="toggleAll"
              />社区后台菜单</label
            >
            <div class="permission-line" v-for="page in pageKeys">
              <label class="check"
                ><input
                  type="checkbox"
                  :disabled="!editable || !permitted(page + ':view')"
                  :checked="form.rights.includes(page + ':view')"
                  @change="changePage(page, $event.target)"
                />{{ label(page + ':view') }}</label
              >
              <div class="checks">
                <label class="check" v-for="right in state.pages[page]"
                  ><input
                    type="checkbox"
                    :disabled="!editable || !permitted(right) || !form.rights.includes(page + ':view')"
                    v-model="form.rights"
                    :value="right"
                  />{{ label(right) }}</label
                >
              </div>
            </div>
            <ScopeEditor
              v-if="form.rights.includes('issues:view')"
              v-model="form.scope"
              :state="state"
              :form="form"
              :editable="editable && can('access:delegate')"
            />
            <h3>关联人员 · {{ state.people?.length || 0 }} 人</h3>
            <p v-for="p in state.people" :key="p.login" class="record-title">
              <UserAvatar :version="p.avatar" :name="p.name" />{{ p.name }} · {{ p.login }}
            </p>
          </template>
        </section>
        <section class="panel fields" v-if="editable || assign">
          <h3>权限变化 · 影响 {{ staff ? 1 : form.members || 0 }} 人</h3>
          <p v-for="(line, change) in delta" :key="change">{{ change }} {{ line }}</p>
          <div class="actions">
            <button class="primary" :disabled="busy">保存{{ noun }}</button
            ><button v-if="!create && !staff" type="button" class="danger" @click="save(true)">删除角色</button>
          </div>
        </section>
        <section class="panel fields" v-if="!create">
          <h3>操作记录</h3>
          <small v-if="!state.history?.length">暂无操作记录</small>
          <details v-for="h in state.history">
            <summary>{{ h.operator_name }} · {{ stamp(h.created) }}</summary>
            <p>变更前 {{ audit(h.previous_value) }}</p>
            <p>变更后 {{ audit(h.next_value) }}</p>
          </details>
        </section>
      </form>
    </template>
  </div>
</template>
