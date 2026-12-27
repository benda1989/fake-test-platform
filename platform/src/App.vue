<script setup>
import { liveSite, connectPreview } from './liveSite'
import SiteFooter from './SiteFooter.vue'
import Picture from './Picture.vue'
import Profile from './Profile.vue'
import { defineAsyncComponent, onMounted, onUnmounted, computed, ref, watch, watchEffect } from 'vue'
import {
  LogOut,
  RefreshCw,
  ArrowUpToLine,
  ArrowUpRight,
  UserRound,
  PanelLeft,
} from 'lucide-vue-next'
import {
  data,
  section,
  admin,
  online,
  blocked,
  staff,
  can,
  mineTabs,
  personal,
  sitePreview,
  loading,
  dialog,
  notice,
  show,
  logout,
  load,
  toast,
  go,
  threadId,
  pendingList,
  backToDiscussions,
  request,
  refreshId,
  recordVisit,
} from './store'
import { issueRoute, memberRoute, list } from './feedback'
const IssuePage = defineAsyncComponent(() => import('./IssuePage.vue'))
const MemberPage = defineAsyncComponent(() => import('./MemberPage.vue'))
import Honors from "./Honors.vue"
const Interactions = defineAsyncComponent(() => import('./Interactions.vue'))
import Portal from './Portal.vue'
import Manage from './Manage.vue'
import Assistant from './Assistant.vue'
const Dialogs = defineAsyncComponent(() => import('./Dialogs.vue'))
const DiscussionPage = defineAsyncComponent(() => import('./DiscussionPage.vue'))

const tabs = {
  home: '社区首页',
  posts: '交流讨论',
  circles: '兴趣圈子',
  activities: '测试活动',
}
const navigation = computed(() => (online.value ? { ...tabs, profile: '我的' } : tabs))
const mineSection = computed(() => (!admin && issueRoute.value ? 'my-issues' : personal.value ? section.value : ''))
const currentTab = computed(() => (mineSection.value ? 'profile' : threadId.value ? 'posts' : section.value))
const pageName = computed(() =>
  section.value === 'categories' ? '全部板块' : mineTabs[mineSection.value] || tabs[section.value],
)
const assistant = ref(null)
const failed = ref(false)
const style = computed(() => ({
  '--accent': (!admin && data.value.view.primary_color) || '#087C72',
  '--cols': (!admin && data.value.view.columns) || 2,
}))
async function refresh() {
  try {
    await load()
    failed.value = false
  } catch (e) {
    failed.value = !data.value.categories.length
    toast(e.message)
  }
}
async function revisit() {
  if (await recordVisit(data.value)) {
    if (['profile', 'my-honors'].includes(section.value)) refreshId.value++
  }
}
function visible() {
  if (!document.hidden && !dialog.value && !pendingList.value) refresh()
}
const post = computed(() =>
  data.value.posts.find((p) => String(p.id) === threadId.value && Object.hasOwn(p, 'attachment_ids')),
)
const profileRoute = computed(() => /^(profile|forgot|bind|reset)(\/|$)/.test(section.value))
watchEffect(() => {
  const title =
    threadId.value && (!admin || staff.value)
      ? post.value?.title
      : !admin && section.value !== 'home'
        ? pageName.value
        : ''
  document.title = (title ? title + ' · ' : '') + (admin ? '管理后台 · ' : '') + '产品共创社区'
})
const header = ref()
const awayFromTop = ref(false)
let headerObserver
function returnToTop() {
  window.scrollTo({ top: 0, behavior: matchMedia('(prefers-reduced-motion: reduce)').matches ? 'instant' : 'smooth' })
  header.value.focus({ preventScroll: true })
}
let timer, disconnectPreview
onMounted(() => {
  headerObserver = new IntersectionObserver(([entry]) => {
    awayFromTop.value = !entry.isIntersecting && entry.boundingClientRect.bottom <= 0
  })
  headerObserver.observe(header.value)
  if (
    !admin &&
    !threadId.value &&
    !personal.value &&
    !profileRoute.value &&
    section.value !== 'categories' &&
    !issueRoute.value &&
    !Object.hasOwn(tabs, section.value)
  )
    go('home')
  if (liveSite) {
    refresh().then(() => {
      disconnectPreview = connectPreview()
    })
    return
  }
  refresh()
  window.addEventListener('focus', visible)
  window.addEventListener('focus', revisit)
  document.addEventListener('visibilitychange', revisit)
  document.addEventListener('click', revisit, true)
  timer = setInterval(visible, 30000)
})
onUnmounted(() => {
  disconnectPreview?.()
  headerObserver.disconnect()
  clearInterval(timer)
  window.removeEventListener('focus', visible)
  window.removeEventListener('focus', revisit)
  document.removeEventListener('visibilitychange', revisit)
  document.removeEventListener('click', revisit, true)
})
</script>

<template>
  <div class="app" :class="{ 'admin-page': admin }" :style="style" :inert="sitePreview">
    <header ref="header" tabindex="-1">
      <div class="wrap head">
        <a class="brand" href="/"><img src="/logo.svg" alt="" />产品共创社区</a>
        <nav v-if="!admin">
          <button
            v-for="(label, key) in navigation"
            :key="key"
            :class="{ active: currentTab === key }"
            :aria-current="currentTab === key ? 'page' : undefined"
            @click="go(key)"
          >
            {{ label }}
          </button>
        </nav>
        <b v-else class="admin-label"><PanelLeft />管理后台</b>
        <div class="actions account">
          <a v-if="admin" href="/">返回前台 <ArrowUpRight /></a>
          <a v-else-if="online && staff" href="/admin">管理后台 <ArrowUpRight /></a>
          <template v-if="online">
            <button class="identity" :aria-label="admin ? '个人设置' : '个人中心'" @click="go('profile')">
              <Picture :version="data.profile?.avatar"
                ><i>{{ data.name?.slice(0, 1) }}</i></Picture
              ><span>{{ data.name }}</span>
            </button>
            <button aria-label="退出登录" title="退出登录" @click="logout"><LogOut /></button>
          </template>
          <template v-else>
            <button v-if="!admin" @click="show('login', {}, { register: true })">注册</button>
            <button class="primary" @click="show('login')"><UserRound />登录</button>
          </template>
        </div>
      </div>
    </header>
    <div v-if="blocked" class="wrap restriction" role="status">
      账号已被拉黑，仅可查看信息。{{ data.profile.block_reason }}
    </div>
    <div v-else-if="data.profile?.muted_until" class="wrap restriction" role="status">
      禁言至 {{ data.profile.muted_until }} ·
      {{ data.profile.mute_reason }}。期间无法发言、提交或跟进反馈、使用助手，仍可加入圈子和测试活动。
    </div>
    <div class="wrap mine-tabs panel" v-if="online && mineSection && !loading" role="group" aria-label="我的栏目">
      <button
        v-for="(label, key) in mineTabs"
        :key="key"
        :aria-current="mineSection === key ? 'page' : undefined"
        @click="key === 'my-issues' ? list() : go(key)"
      >
        {{ label }}
      </button>
    </div>
    <main class="wrap" :class="{ 'mine-page': online && mineSection }" :aria-label="admin ? undefined : pageName">
      <div v-if="loading" class="empty">正在加载社区…</div>
      <div v-else-if="failed && !online" class="empty">
        无法连接社区服务 <button class="outline" @click="refresh"><RefreshCw />重新连接</button>
      </div>
      <div v-else-if="personal && !online" class="panel empty">
        登录后查看自己的记录 <button class="primary" @click="show('login')">登录</button>
      </div>
      <Profile v-else-if="profileRoute" :key="section + data.username" />
      <template v-else-if="threadId && (!admin || can('posts:view'))">
        <DiscussionPage
          v-if="post"
          :key="section + data.username + data.permissions.join()"
          :post="post"
          @back="backToDiscussions"
        />
        <div v-else-if="pendingList" class="empty">正在加载讨论…</div>
        <div v-else class="panel empty">
          <h1>讨论暂不可见</h1>
          <p>帖子可能已移除，或仅对特定成员开放。</p>
          <div class="actions" style="justify-content: center; margin-top: 18px">
            <button class="outline" @click="backToDiscussions">返回列表</button>
            <button v-if="!online" class="primary" @click="show('login')">登录后查看</button>
          </div>
        </div>
      </template>
      <template v-else-if="issueRoute && (!admin || can('issues:view'))">
        <IssuePage v-if="online" :key="issueRoute + data.username + data.permissions.join()" />
        <div v-else class="panel empty">
          登录后查看自己的记录 <button class="primary" @click="show('login')">登录</button>
        </div>
      </template>
      <MemberPage v-else-if="admin && can('circle:manage') && memberRoute" :key="memberRoute + '-' + data.username" />
      <template v-else-if="admin">
        <Manage v-if="staff" />
        <div v-else class="gate panel">
          <div class="gate-art"></div>
          <div>
            <p class="eyebrow">社区平台 · 社区运营</p>
            <h1>管理后台</h1>
            <p>{{ online ? '当前账号仅有社区成员权限，请切换账号。' : '请使用公司人员或社区管理员账号登录。' }}</p>
            <button v-if="online" class="primary" @click="logout">退出当前账号</button>
            <button v-else class="primary" @click="show('login')">登录管理后台 <ArrowUpRight /></button>
          </div>
        </div>
      </template>
      <div v-else-if="personal && data.loadedRoute !== section" class="empty">
        <button v-if="!pendingList" @click="refresh">重试</button><template v-else>加载中…</template>
      </div>
      <Honors v-else-if="section === 'my-honors'" :key="data.username" />
      <Interactions v-else-if="section === 'interactions'" :key="data.username" />
      <Portal v-else @find-activity="assistant?.find($event)" />
    </main>
    <SiteFooter v-if="!admin && data.site" :site="data.site" :signed="online" />
    <button
      v-if="awayFromTop && !dialog"
      class="back-to-top"
      type="button"
      title="返回顶部"
      aria-label="返回顶部"
      @click="returnToTop"
    >
      <ArrowUpToLine />
    </button>
    <Assistant
      ref="assistant"
      v-if="!admin && !sitePreview && !loading && (!online || can('ai:chat'))"
      :key="data.username"
    />
    <Dialogs v-if="dialog" :key="dialog.kind" />
    <div v-if="notice" class="toast" role="status">{{ notice }}</div>
  </div>
</template>
