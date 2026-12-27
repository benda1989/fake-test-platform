import { homeWidgets } from './siteWidgets'
import { ref, computed, nextTick, watch } from 'vue'

const defaults = {
  permissions: [],
  categories: [],
  circles: [],
  posts: [],
  replies: [],
  activities: [],
  issues: [],
  signups: [],
  history: [],
  members: [],
  products: [],
  productRows: [],
  view: {},
}
export const data = ref({ ...defaults })
export const online = computed(() => !!data.value.username)
export const blocked = computed(() => !!Number(data.value.profile?.blocked))
export const can = (action) => data.value.permissions.includes(action)
export const pages = [
  'home',
  'users',
  'categories',
  'products',
  'circles',
  'posts',
  'activities',
  'signups',
  'issues',
  'site',
  'staff',
  'roles',
  'honors',
]
export const staff = computed(() => pages.some((k) => can(k + ':view')))
export const mineTabs = {
  profile: '个人信息',
  signups: '测试活动',
  'my-issues': '问题与建议',
  'my-circles': '圈子',
  'my-posts': '帖子',
  interactions: '互动',
  'my-honors': '我的荣耀',
}
const params = new URLSearchParams(location.search)
export const sitePreview = params.has('preview') && window.parent !== window
const previewGuest = sitePreview && params.get('audience') === 'guest'
const listKind = (route) => route.replace(/^my-/, '').split('/')[0]
export const personal = computed(() => !admin && Object.hasOwn(mineTabs, section.value))
export const admin = location.pathname.replace(/\/$/, '') === '/admin'
function resolveRoute(route) {
  if (route === 'history' || route === 'issues') return admin ? 'issues' : 'my-issues'
  return route
}
function readRoute() {
  const hash = location.hash.slice(1) || 'home'
  const route = resolveRoute(hash)
  if (route !== hash) history.replaceState(history.state, '', '#' + route)
  return route
}
export const section = ref(readRoute())
export const searchPlaceholder = '输入关键字搜索'
export const filter = ref('')
export const category = ref('')
export const circle = ref('')
export const dialog = ref(null)
export const notice = ref('')
export const busy = ref(false)
export const loading = ref(true)
let timer,
  current = 0

export function toast(text) {
  notice.value = text
  clearTimeout(timer)
  timer = setTimeout(() => (notice.value = ''), 3500)
}
export const profileDirty = ref(false)
export const leaveProfile = () => !profileDirty.value || window.confirm('资料尚未保存，确定放弃修改吗？')
export function go(to, cat = '', group = '') {
  to = resolveRoute(to)
  if (section.value !== to && !leaveProfile()) return
  facets.value = {}
  category.value = cat
  circle.value = group
  filter.value = ''
  if (section.value !== to) dialog.value = null
  section.value = to
  location.hash = to
  window.scrollTo(0, 0)
}
export const threadId = computed(
  () => /^posts\/([1-9][0-9]{0,18})(?:\/reply\/[1-9][0-9]{0,18})?$/.exec(section.value)?.[1],
)
export const anchorId = computed(() => section.value.split('/')[3])
export function openDiscussion(id, event, anchor) {
  if (event) {
    if (event.ctrlKey || event.metaKey || event.shiftKey || event.altKey || event.button !== 0) return
    event.preventDefault()
  }
  const route = 'posts/' + id + (anchor ? '/reply/' + anchor : '')
  if (section.value === route) return
  const fromList = ['posts', 'home', 'my-posts', 'interactions'].includes(section.value)
  if (fromList) {
    // Store UI context on the list history entry only. Detail URLs contain only the post ID.
    history.replaceState(
      {
        discussionList: {
          ...remember(),
          who: data.value.username,
          filter: filter.value,
          category: category.value,
          circle: circle.value,
          y: scrollY,
        },
      },
      '',
    )
  }
  history.pushState({ fromList }, '', '#' + route)
  section.value = route
  dialog.value = null
  window.scrollTo(0, 0)
}
export function backToDiscussions() {
  if (history.state?.fromList) history.back()
  else go('posts')
}
window.onhashchange = () => {
  const next = readRoute()
  if (section.value === next) return
  if (!leaveProfile()) return history.replaceState(null, "", "#" + section.value)
  const saved = history.state?.discussionList
  section.value = next
  dialog.value = null
  filter.value = category.value = circle.value = ''
  if (saved && saved.who === data.value.username && ['posts', 'home', 'my-posts', 'interactions'].includes(next)) {
    restorePosition(saved)
    filter.value = saved.filter
    category.value = saved.category
    circle.value = saved.circle
    nextTick(() => window.scrollTo(0, saved.y))
  } else window.scrollTo(0, 0)
}
export async function request(path, body, method = body ? 'POST' : 'GET', session = null) {
  const token = sessionStorage.getItem('gg-session')
  const res = await fetch('/jeecg-boot/' + path, {
    method,
    headers: {
      'Content-Type': 'application/json',
      ...(session ? { 'X-Community-Session': session } : {}),
      ...(token ? { 'X-Access-Token': token } : {}),
    },
    body: body ? JSON.stringify(body) : undefined,
  })
  const raw = await res.text()
  const payload = raw ? JSON.parse(raw) : {}
  if (res.status === 401 || payload.code === 401) {
    if (token !== sessionStorage.getItem('gg-session')) throw new Error('登录状态已更新')
    ++current
    loading.value = false
    pendingList.value = false
    sessionStorage.removeItem('gg-session')
    data.value = { ...defaults }
    facets.value = {}
    filter.value = category.value = circle.value = ''
    range = 1
    pageNumber.value = 1
    dialog.value = { kind: 'login' }
    throw new Error('请重新登录')
  }
  if (payload.code === 'ACCOUNT_BLOCKED' && token === sessionStorage.getItem('gg-session') && !blocked.value) {
    dialog.value = null
    load().catch((e) => toast(e.message))
  }
  if (!res.ok || payload.success === false) {
    const error = new Error(payload.reply || payload.message || '操作失败，请重试')
    error.status = res.status
    error.code = payload.code
    throw error
  }
  return payload
}
export const facets = ref({})
export const feedbackQuery = ref({ tab: '全部', keyword: '', sort: '最近更新' })
export const pagination = ref({})
export const pageNumber = ref(1)
export const pageSize = ref(20)
export const pendingList = ref(false)
export const listError = ref('')
export const replySort = ref('')
export const replyWindow = ref({})
export const historyWindow = ref({})
export const refreshId = ref(0)
export const recruitingStatus = '发布'
export const canSubmitActivityFeedback = (participation) =>
  online.value && can('issue:add') && ['已报名', '参与中', '已完成'].includes(participation)
export const activityLabel = (status) => (status === recruitingStatus ? '招募中' : status)
export const visibleActivities = computed(() => data.value.activities)
export const currentQuery = computed(() =>
  ['issues', 'my-issues'].includes(section.value)
    ? feedbackQuery.value
    : {
        ...facets.value,
        keyword: filter.value,
        category: category.value || facets.value.category,
        circle: circle.value || facets.value.circle,
      },
)
export function clean(obj) {
  return Object.fromEntries(Object.entries(obj).filter(([, x]) => x !== '' && x != null && x !== false))
}
export function fetchList(
  kind,
  options = {},
  management = (admin && can(kind + ':view')) || (admin && ['replies', 'history', 'members'].includes(kind)),
  mine = false,
) {
  const token = sessionStorage.getItem('gg-session')
  return request(
    'community/' +
      (token && !previewGuest ? '' : 'public/') +
      (mine ? 'mine/' : 'list/') +
      kind +
      '?' +
      new URLSearchParams(clean({ ...options, admin: management && !!token })),
  )
}
const routeList = () =>
  (admin && section.value === 'products') ||
  ['my-issues', 'my-posts', 'my-circles', 'categories', 'activities', 'posts', 'circles', 'issues', 'signups'].includes(
    section.value,
  )
let range = 1,
  reloadTimer
function remember() {
  return {
    who: data.value.username,
    filter: filter.value,
    category: category.value,
    circle: circle.value,
    facets: { ...facets.value },
    range,
    page: pageNumber.value,
    size: pageSize.value,
    y: scrollY,
  }
}
export function listPosition() {
  return remember()
}
let restoreY
export function restorePosition(saved) {
  if (!saved || saved.who !== data.value.username) return
  filter.value = saved.filter
  category.value = saved.category
  circle.value = saved.circle
  facets.value = saved.facets || {}
  pageNumber.value = saved.page || 1
  pageSize.value = saved.size || 20
  range = saved.range || 1
  restoreY = saved.y
}
export function navigateList(to, options = {}) {
  go(to)
  const { keyword = '', category: cat = '', circle: group = '', ...other } = options
  if (section.value === 'my-issues') {
    feedbackQuery.value = { tab: options.tab || '全部', activity: options.activity || '', sort: '最近更新' }
  } else if (to === 'issues') feedbackQuery.value = { tab: '全部', sort: '最近更新', ...options }
  else {
    filter.value = keyword
    category.value = cat
    circle.value = group
    facets.value = other
  }
}
function schedule() {
  clearTimeout(reloadTimer)
  ++current
  pendingList.value = true
  reloadTimer = setTimeout(() => load(false).catch((e) => toast(e.message)), 110)
}
watch(
  section,
  (next, old) => {
    if (next === old) return
    replyWindow.value = {}
    historyWindow.value = {}
    replySort.value = ''
    pageNumber.value = 1
    range = 1
    facets.value = {}
    if (!loading.value) schedule()
  },
  { flush: 'sync' },
)
watch(
  currentQuery,
  () => {
    if (!routeList()) return
    range = 1
    pageNumber.value = 1
    if (!loading.value) schedule()
  },
  { deep: true, flush: 'sync' },
)
export function jump(page, size = pageSize.value) {
  pageSize.value = size
  pageNumber.value = page
  schedule()
}
export async function more() {
  if (!pagination.value.cursor || pendingList.value) return
  const n = current,
    kind = listKind(section.value)
  pendingList.value = true
  listError.value = ''
  try {
    const page = await fetchList(
      kind,
      { ...currentQuery.value, cursor: pagination.value.cursor },
      admin,
      personal.value,
    )
    if (n !== current) return
    const rows = data.value[kind],
      seen = new Set(rows.map((i) => i.id))
    if (page.missing || page.total !== pagination.value.total) toast('有新动态，刷新查看')
    if (page.missing) return await load()
    rows.push(...page.items.filter((i) => !seen.has(i.id)))
    pagination.value = page
    range++
  } catch (e) {
    listError.value = e.message
  } finally {
    if (n === current) pendingList.value = false
  }
}
export async function windowPage(kind, page = 1, anchor = '', append = false) {
  const id = section.value.split('/')[1],
    n = current
  const r = kind === 'replies'
  const options = r ? { post: id, sort: replySort.value, anchor, page } : { issue: id, page }
  try {
    const result = await fetchList(kind, options)
    if (n !== current) return
    if (result.missing) {
      toast('原回复已删除')
      return false
    }
    const items = r ? result.items : [...result.items].reverse()
    const old = data.value[kind]
    const seen = new Set(old.map((i) => i.id))
    const extra = items.filter((i) => !seen.has(i.id))
    if (append) data.value[kind] = r ? [...old, ...extra] : [...extra, ...old]
    else data.value[kind] = items
    if (r) replyWindow.value = result
    else historyWindow.value = result
    return true
  } catch (e) {
    toast(e.message)
    await load()
    return false
  }
}
// Only foreground visits count. The periodic data refresh must never mark an idle tab active.
let lastVisit = ''
export async function recordVisit({ username, profile }) {
  if (admin || sitePreview || document.hidden || !username || Number(profile?.blocked)) return
  const day = new Date(Date.now() + 8 * 3600000).toISOString().slice(0, 10)
  const key = username + '/' + day
  if (lastVisit === key) return
  lastVisit = key
  try {
    await request('community/honors/visit', {})
    return data.value.username === username
  } catch {
    // Retry on the next interaction without blocking the page.
    if (lastVisit === key) lastVisit = ''
  }
}
export async function load(metadata = true) {
  clearTimeout(reloadTimer)
  const order = ++current,
    token = sessionStorage.getItem('gg-session'),
    route = section.value
  const signed = !!token && !previewGuest,
    kind = listKind(route),
    id = route.split('/')[1]
  if (admin && kind === 'products') pendingList.value = true
  let page, windowData
  listError.value = ''
  try {
    // Refresh moderation and site settings on navigation, while reusing them for list filters.
    if (route !== data.value.loadedRoute || ((route === 'home' || admin) && signed)) metadata = true
    const base = metadata ? await request('community/' + (signed ? 'home?admin=' + admin : 'public')) : data.value
    if (order !== current) return
    const result = { ...defaults, ...base, replies: [], history: [], members: [], selectedActivity: null }
    if (kind !== 'issues' && route !== 'home') result.issues = []
    if (kind !== 'posts' && route !== 'home') result.posts = []
    if (kind !== 'signups') result.signups = []
    if (kind !== 'home') {
      delete result.dashboard
      delete result.homeBlocks
    }
    if (route === 'home' && !signed && !metadata) Object.assign(result, await request('community/public'))
    const permitted = (k) => base.permissions?.includes(k + ':view')
    const allowed =
      !admin ||
      (!route.startsWith('my-') &&
        permitted(kind) &&
        (!(kind === 'circles' && id) || base.permissions.includes('circle:manage')))
    if (admin && signed) {
      const first = pages.find(permitted)
      if (!allowed && first && !/^(profile|forgot|bind|reset)(\/|$)/.test(route)) {
        data.value = { ...defaults, ...base }
        history.replaceState(null, '', '#' + first)
        section.value = first
        return await load()
      }
      if (data.value.permissions.join() !== base.permissions.join()) dialog.value = null
    }
    if (!admin) {
      const site =
        metadata || !base.site
          ? await request(
              'community/' +
                (sitePreview ? 'site/preview?source=' + encodeURIComponent(params.get('preview')) : 'public/site'),
            )
          : base.site
      result.site = site
      result.view = {
        columns: site.columns,
        primary_color: site.primary_color,
        hero_text: site.hero_text,
        ...(base.overrides || {}),
      }
    }
    if (order !== current) return
    const tasks = []
    const add = (k, opt = {}, target = k) =>
      tasks.push(
        fetchList(k, opt, admin && permitted(k)).then((x) => {
          result[target] = x.items
          return x
        }),
      )
    if (allowed) {
      if(admin&&kind==='activities')tasks.push(request('community/activity/types').then(x=>result.activityTypes=x))
      if (route === 'home') {
        if (admin) {
          if (permitted('issues')) add('issues', { size: 6 })
        } else {
          if (signed && result.site.modules.some((m) => m.visible && m.key === 'cards'))
            tasks.push(request('community/dashboard').then((x) => (result.dashboard = x)))
          tasks.push(homeWidgets(result.site, signed, result, fetchList).then((blocks) => (result.homeBlocks = blocks)))
        }
      } else if (routeList() && (signed || (!personal.value && kind !== 'issues'))) {
        const options = { ...currentQuery.value, size: admin ? pageSize.value : 20, page: admin ? pageNumber.value : 1 }
        tasks.push(
          (async () => {
            let res = await fetchList(kind, options, admin, personal.value)
            const rows = res.items.slice()
            for (let p = 1; !admin && p < range && res.cursor; p++) {
              res = await fetchList(kind, { ...options, cursor: res.cursor }, false, personal.value)
              rows.push(...res.items)
            }
            // The home snapshot provides product choices without management IDs.
            if (kind === 'products') result.productRows = rows
            else result[kind] = rows
            page = res
          })(),
        )
      } else if (threadId.value) {
        result.posts = []
        tasks.push(
          fetchList('posts', { id }).then(async (x) => {
            result.posts = x.items
            if (signed && x.items.length) {
              windowData = await fetchList('replies', {
                post: id,
                anchor: !replyWindow.value.page ? anchorId.value : undefined,
                sort: replySort.value,
                page: replyWindow.value.page || 1,
              })
              result.replies = windowData.items
            }
          }),
        )
      } else if (kind === 'issues' && signed && id !== 'new') {
        add('issues', { id })
        tasks.push(
          fetchList('history', { issue: id }).then((x) => {
            windowData = x
            result.history = x.items.slice().reverse()
          }),
        )
      } else if (kind === 'circles' && id && admin) add('circles', { id })
      if (
        !personal.value &&
        (kind === 'posts' || kind === 'issues' || (route === 'home' && admin && permitted('issues')))
      ) {
        if (signed || !base.categories?.length) add('categories', { size: 50 })
        if (kind === 'posts' && signed)
          add('circles', {
            size: 50,
            ...(!admin && !base.permissions.includes('posts:view') ? { joined: 'true' } : {}),
          })
      }
      if ((kind === 'issues' || kind === 'signups') && signed) {
        add('activities', { size: 50, feedbackChoices: !admin })
        const selected = history.state?.activity
        if (selected)
          tasks.push(fetchList('activities', { id: selected }).then((x) => (result.selectedActivity = x.items[0])))
      }
    }
    // On a restored session, persist the visit before the profile reads its calendar.
    if (signed && base.username !== data.value.username) tasks.push(recordVisit(base))
    await Promise.all(tasks)
    if (order !== current) return
    if (route !== section.value) return await load()
    if (result.selectedActivity && !result.activities.some((i) => i.id === result.selectedActivity.id))
      result.activities.unshift(result.selectedActivity)
    result.loadedRoute = route
    data.value = result
    pagination.value = page || {}
    if (page && admin) pageNumber.value = page.page
    if (windowData && kind === 'posts') replyWindow.value = windowData
    if (windowData && kind === 'issues') historyWindow.value = windowData
    if (metadata) refreshId.value++
    if (restoreY != null) {
      const y = restoreY
      restoreY = null
      await nextTick()
      requestAnimationFrame(() => window.scrollTo(0, y))
    }
  } catch (e) {
    if (order === current) {
      if (admin && e.status === 403 && metadata) {
        data.value = { ...defaults }
        dialog.value = null
      }
      listError.value = e.message
      if (id && ['posts', 'issues'].includes(kind)) data.value = { ...data.value, [kind]: [], history: [], replies: [] }
    }
    throw e
  } finally {
    if (order === current) {
      pendingList.value = false
      loading.value = false
    }
  }
}
export async function login(form) {
  const { result } = await request('sys/login', form)
  if (!result?.token) throw new Error('登录失败')
  sessionStorage.setItem('gg-session', result.token)
  facets.value = {}
  filter.value = category.value = circle.value = ''
  range = 1
  pageNumber.value = 1
  try {
    await load()
  } catch (e) {
    sessionStorage.removeItem('gg-session')
    throw e
  }
  dialog.value = null
}
export async function logout() {
  try {
    await request('sys/logout', {})
  } catch {}
  sessionStorage.removeItem('gg-session')
  data.value = { ...defaults }
  dialog.value = null
  go('home')
  await load()
}
export async function show(kind, item = {}, extra = {}) {
  if (item.id && ['post', 'activity', 'activityInfo', 'activityStatus'].includes(kind) && !extra.readonly) {
    const n = current
    try {
      const result = await fetchList(kind === 'post' ? 'posts' : 'activities', { id: item.id })
      if (n !== current) return
      if (!result.items.length) return toast('内容已下线')
      item = result.items[0]
    } catch (e) {
      return toast(e.message)
    }
  }
  if (kind === 'post' && online.value) {
    try {
      const owner = data.value.username
      const [cats, groups] = await Promise.all([
        fetchList('categories', { size: 50 }),
        fetchList('circles', { size: 50, ...(!can('post:moderate') ? { joined: 'true' } : {}) }),
      ])
      if (owner !== data.value.username) return
      data.value.categories = cats.items
      data.value.circles = groups.items
    } catch (e) {
      return toast(e.message)
    }
  }
  dialog.value = !online.value && !['login', 'activityInfo'].includes(kind) ? { kind: 'login' } : { kind, item, extra }
}
export async function save(path, body = {}, method = 'POST', message = '已保存', close = true) {
  if (!online.value) return show('login')
  if (busy.value) return
  busy.value = true
  try {
    const receipt = await request('community/' + path, body, method)
    if (close) dialog.value = null
    toast(message)
    await load()
    return receipt || true
  } catch (e) {
    toast(e.message)
    return false
  } finally {
    busy.value = false
  }
}
export function confirmAction(options) {
  if (dialog.value || busy.value) return Promise.resolve(false)
  return new Promise((resolve) => {
    dialog.value = { kind: 'confirm', item: options }
    // Closing, navigating away or losing access all cancel the pending action.
    watch(dialog, (_, previous) => resolve(previous.accepted === true), { once: true, flush: 'sync' })
  })
}
export async function remove(path, target, name, action = '删除') {
  const title = action + target
  const message = name ? `确定要${action}「${name}」吗？` : `确定要${title}吗？`
  if (await confirmAction({ title, action, message, danger: true })) {
    return save(path, null, 'DELETE', '操作成功', false)
  }
}
export function match(...fields) {
  const key = filter.value.trim().toLowerCase()
  return (
    !key ||
    fields.some((x) =>
      String(x ?? '')
        .toLowerCase()
        .includes(key),
    )
  )
}
export const posts = computed(() => data.value.posts)
export const replies = (id) => data.value.replies.filter((r) => r.post_id === id)
export const stamp = (value) =>
  String(value ?? '')
    .replace('T', ' ')
    .slice(0, 16)
export const types = ['产品问题', '改进建议', '测试反馈']
export const statuses = ['待处理', '处理中', '已解决', '已关闭']
