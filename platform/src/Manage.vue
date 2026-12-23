<script setup>
import ActivityTypes from './ActivityTypes.vue'
import {routeLabel} from './activityRoute'
import { adminActivityLabel, range, mayExit, exitActivity } from './activityPlan'
import UserAvatar from './UserAvatar.vue'
import RelativeTime from './RelativeTime.vue'
import EntryLogo from './EntryLogo.vue'
import Like from './Like.vue'
import Pager from './Pager.vue'
import Filters from './Filters.vue'
import Users from './Users.vue'
import { computed, defineAsyncComponent } from 'vue'
import IssueList from './IssueList.vue'
import { list, openIssue, tickets, compare, submitter } from './feedback'
import {
  SlidersHorizontal,
  Contact,
  ShieldCheck,
  LayoutDashboard,
  Layers3,
  Package,
  Users as People,
  MessagesSquare,
  FlaskConical,
  ClipboardList,
  Inbox,
  ListChecks,
  Plus,
  ArrowRight,
  PencilLine,
  RefreshCw,
} from 'lucide-vue-next'
import {
  data as d,
  can,
  confirmAction,
  busy,
  pendingList,
  section,
  show,
  load,
  toast,
  go,
  openDiscussion,
  remove,
  save,
  stamp,
  facets,
} from './store'

async function withdraw(row) {
  if (
    await confirmAction({
      title: '撤下活动',
      action: '撤下',
      danger: true,
      message: '撤下「' + row.title + '」后会转为草稿并暂停自动切换。保留原计划和报名记录，前台将隐藏该活动。',
    })
  )
    await save('activity/' + row.id, null, 'DELETE', '已转为草稿', false)
}
const HonorAdmin = defineAsyncComponent(() => import("./HonorAdmin.vue"))
const AccessPanel = defineAsyncComponent(() => import('./AccessPanel.vue'))
const SiteEditor = defineAsyncComponent(() => import('./SiteEditor.vue'))
const menus = computed(() =>
  [
    ['home', '运营总览', LayoutDashboard],
    ['users', '用户管理', People],
    ['categories', '板块管理', Layers3],
    ['products', '产品管理', Package],
    ['circles', '圈子管理', People],
    ['posts', '讨论管理', MessagesSquare],
    ['activities', '测试活动', FlaskConical],
    ['signups', '参与名单', ClipboardList],
    ['issues', '反馈管理', Inbox],
    ['honors', '荣耀管理', ListChecks],
    ['site', '站点配置', SlidersHorizontal],
    ['staff', '人员管理', Contact],
    ['roles', '角色管理', ShieldCheck],
  ].filter((m) => can(m[0] + ':view')),
)
const page = computed(() => menus.value.find((m) => m[0] === section.value.split('/')[0]) || menus.value[0])
const key = computed(() => page.value[0])
const create = {
  categories: { kind: 'category', label: '新增板块', grant: 'category:manage' },
  products: { kind: 'product', label: '新增产品', grant: 'product:manage' },
  circles: { kind: 'circle', label: '新建圈子', grant: 'circle:manage' },
  activities: { kind: 'activity', label: '新建活动', grant: 'activity:publish' },
}
const mayCreate = computed(() => can(create[key.value]?.grant))
const catalog = computed(() => ['categories', 'products'].includes(key.value))
const stats = computed(() =>
  [
    ['测试活动', d.value.stats?.activities || 0, 'activities', FlaskConical],
    ['报名人次', d.value.stats?.signups || 0, 'signups', ClipboardList],
    ['待处理反馈', d.value.stats?.waiting || 0, 'issues', Inbox],
    ['已解决', d.value.stats?.solved || 0, 'issues', ListChecks],
  ].filter(([, , key]) => can(key + ':view')),
)
function navigate(target, id = '') {
  if (target === 'issues') list()
  else {
    go(target)
    if (id) facets.value.activity = id
  }
}
const loadingProducts = computed(() => key.value === 'products' && pendingList.value)
const rows = computed(() => {
  if (key.value === 'products') return d.value.productRows
  if (key.value === 'home') return [...tickets.value].sort((a, b) => compare(a, b)).slice(0, 6)
  return d.value[key.value] || []
})
</script>

<template>
  <div class="back">
    <aside class="panel side">
      <strong>{{ can('category:manage') ? '社区管理员' : can('activity:publish') ? '产品团队' : '社区后台' }}</strong>
      <template v-for="([id, label, icon], i) in menus" :key="id">
        <strong
          v-if="['staff', 'roles', 'site'].includes(id) && !['staff', 'roles', 'site'].includes(menus[i - 1]?.[0])"
          class="system-label"
          >系统配置</strong
        >
        <button :class="{ on: id === key }" @click="navigate(id)"><component :is="icon" />{{ label }}</button>
      </template>
    </aside>
    <div class="workspace">
      <div class="section-title">
        <h1>{{ page[1] }}</h1>
        <div class="actions">
          <button
            class="outline"
            @click="
              load()
                .then(() => toast('已刷新'))
                .catch((e) => toast(e.message))
            "
          >
            <RefreshCw />刷新
          </button>
          <button
            v-if="mayCreate"
            class="primary"
            :disabled="loadingProducts"
            @click="show(create[key].kind)"
          >
            <Plus />{{ create[key].label }}
          </button>
          <button
            v-if="section === key && ['staff', 'roles'].includes(key) && can(key + ':edit')"
            class="primary"
            @click="go(key + '/new')"
          >
            <Plus />{{ key === 'staff' ? '新增人员' : '新增角色' }}
          </button>
        </div>
      </div>
      <div class="stats" v-if="key === 'home'">
        <button
          v-for="[name, value, to, icon] in stats"
          :key="name"
          class="panel"
          @click="to === 'issues' ? list(name === '已解决' ? name : '待处理') : go(to)"
        >
          <div class="row">{{ name }} <component :is="icon" /></div>
          <b>{{ value }}</b>
        </button>
      </div>
      <AccessPanel v-if="['roles', 'staff'].includes(key)" :area="key" :key="section + d.permissions.join()" />
      <HonorAdmin v-else-if="key === 'honors'" :key="d.username + d.permissions.join()" />
      <SiteEditor v-else-if="key === 'site'" :key="d.permissions.join()" />
      <div v-else-if="key === 'home' && !can('issues:view')" class="panel empty">已按当前角色展示可用统计</div>
      <Users v-else-if="key === 'users'" :key="section" />
      <IssueList v-else-if="key === 'issues'" />
      <section v-else class="panel">
        <div class="bar" v-if="key === 'home'">
          <h2>近期反馈</h2>
          <button @click="list()">处理反馈 <ArrowRight /></button>
        </div>
        <Filters v-else-if="!catalog" :key="key" />
        <ActivityTypes v-if="key==='activities'" :items="d.activityTypes||[]"/>
        <div class="scroll">
          <table class="admin-table" :class="key">
            <thead>
              <tr>
                <th>{{ key === 'signups' ? '参与人' : '名称 / 标题' }}</th>
                <th>详情</th>
                <th v-if="key === 'posts'">回复</th>
                <th v-else>状态</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="r in rows" :key="r.id">
                <td>
                  <div class="record-title">
                    <EntryLogo v-if="catalog || ['activities', 'circles'].includes(key)" :kind="key" :item="r" />
                    <UserAvatar v-else :version="r.avatar" :name="r.applicant || r.author" />
                    <div>
                      <b>{{ key === 'signups' ? r.applicant || r.login_name || r.user_id : r.name || r.title }}</b>
                      <small>
                        <template v-if="key === 'home'">{{ submitter(r) }}</template>
                        <template v-else-if="key === 'signups'">{{ r.login_name || r.user_id }}</template>
                        <template v-else>{{ r.author || r.create_by || '社区团队' }}</template>
                        ·
                        <RelativeTime v-if="key === 'posts'" :value="r.create_time" />
                        <template v-else>{{
                          stamp(key === 'signups' ? r.signup_time : r.create_time).slice(0, 10)
                        }}</template>
                      </small>
                    </div>
                  </div>
                </td>
                <template v-if="catalog || key === 'circles'">
                  <td>
                    <span v-if="catalog" class="row-description" :title="r.description">{{
                      r.description || '—'
                    }}</span>
                    <template v-else
                      >{{ r.members }} 位成员<small class="row-description" :title="r.description">{{
                        r.description
                      }}</small></template
                    >
                  </td>
                  <td>
                    <span class="tag">{{ r.status ? '启用' : '停用' }}</span>
                  </td>
                  <td>
                    <button v-if="mayCreate && r.id" :disabled="loadingProducts" @click="show(create[key].kind, r)">
                      编辑
                    </button>
                    <button v-if="key === 'circles' && mayCreate" @click="go('circles/' + r.id + '/members')">
                      成员
                    </button>
                    <button
                      v-else-if="mayCreate && r.id"
                      :disabled="loadingProducts"
                      class="danger"
                      @click="remove(create[key].kind + '/' + r.id, key === 'products' ? '产品' : '板块', r.name)"
                    >
                      删除
                    </button>
                  </td>
                </template>
                <template v-else-if="key === 'posts'">
                  <td>{{ r.category }} · {{ r.circle || '公开' }}<br /><Like :kind="key" :item="r" /></td>
                  <td>{{ r.comments }}</td>
                  <td>
                    <button @click="openDiscussion(r.id)">{{ can('reply:add') ? '查看与回应' : '查看回复' }}</button>
                    <template v-if="can('post:moderate')">
                      <button @click="show('post', r)">编辑</button
                      ><button class="danger" @click="remove('post/' + r.id, '帖子', r.title)">删除</button>
                    </template>
                  </td>
                </template>
                <template v-else-if="key === 'activities'">
                  <td>
                    <small v-if="routeLabel(r)">{{routeLabel(r)}}</small>
                    <small v-if="r.legacy_route">待补归属</small>
                    <small v-if="r.needs_staff" class="danger">未匹配专员，请检查授权</small>
                    <span v-if="can('signups:view')">{{ r.registrations }} 人报名</span
                    ><small>{{ r.arrangement }}</small>
                    <template v-if="r.recruit_start">
                      <small>招募 · {{ range(r, 'recruit') }}</small>
                      <small>测试 · {{ range(r, 'test') }}</small>
                      <small>反馈 · {{ range(r, 'feedback') }}</small>
                    </template>
                  </td>
                  <td>
                    <button
                      v-if="can('activity:publish')"
                      class="tag activity-status"
                      aria-haspopup="dialog"
                      :aria-label="'修改活动状态，当前' + adminActivityLabel(r)"
                      title="修改活动状态"
                      :disabled="busy"
                      @click="show('activityStatus', r)"
                    >
                      {{ adminActivityLabel(r) }}<PencilLine aria-hidden="true" />
                    </button>
                    <span v-else class="tag">{{ adminActivityLabel(r) }}</span>
                  </td>
                  <td>
                    <button v-if="can('activity:publish')" @click="show('activity', r)">编辑</button>
                    <button v-else @click="show('activityInfo', r)">查看活动</button>
                    <button v-if="can('signups:view')" @click="navigate('signups', r.id)">名单</button>
                    <button
                      v-if="can('activity:delete') && (Number(r.automatic) || r.status !== '草稿')"
                      class="danger"
                      @click="withdraw(r)"
                    >
                      撤下
                    </button>
                  </td>
                </template>
                <template v-else-if="key === 'signups'">
                  <td>
                    {{ r.title }}<small>{{ r.remark }}</small>
                  </td>
                  <td>
                    <span class="tag">{{ r.participate_status }}</span>
                  </td>
                  <td>
                    <button v-if="can('signup:manage')" @click="show('progress', r)">更新参与状态</button>
                    <button v-if="mayExit(r)" class="danger" :disabled="busy" @click="exitActivity(r)">踢出</button>
                  </td>
                </template>
                <template v-else>
                  <td>
                    {{ r.type
                    }}<small>{{ r.category || '未分类' }} · {{ r.activity || r.product_ref || '社区' }}</small>
                  </td>
                  <td>
                    <span class="tag">{{ r.status }}</span>
                  </td>
                  <td>
                    <button @click="openIssue(r.id)">
                      {{ r.allowed?.includes('feedback:reply') ? '回复与处理' : r.allowed?.includes('feedback:append')?'查看与补充':'查看详情' }}
                    </button>
                    <button v-if="r.allowed?.includes('issue:manage')" @click="show('classify', r)">分类</button>
                  </td>
                </template>
              </tr>
            </tbody>
          </table>
        </div>
        <div v-if="loadingProducts" class="empty" role="status">正在加载产品…</div>
        <div v-else-if="!rows.length" class="empty">暂无相关记录</div>
        <Pager v-if="key !== 'home' && !loadingProducts" />
      </section>
    </div>
  </div>
</template>
<style scoped>
.activities button.activity-status {
  padding: 5px 9px;
  gap: 5px;
}
.activity-status svg {
  width: 13px;
  height: 13px;
}
.activity-status:hover {
  background: color-mix(in srgb, var(--accent) 15%, white);
}
</style>
