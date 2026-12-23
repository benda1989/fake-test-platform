import { computed, ref, watch, nextTick } from 'vue'
import { data, section, admin, dialog, go, feedbackQuery, listPosition, restorePosition } from './store'

export const issueRoute = computed(() => /^issues\/(new|[1-9]\d*)$/.exec(section.value)?.[1])
export const memberRoute = computed(() => /^circles\/([1-9]\d*)\/members$/.exec(section.value)?.[1])
const defaults = () => ({
  tab: '全部',
  keyword: '',
  type: '',
  product: '',
  activity: '',
  category: '',
  sort: '最近更新',
})
export const query = feedbackQuery
query.value = defaults()
export const removed = ref(false)
export function reset(tab = '全部') {
  query.value = { ...defaults(), tab }
  removed.value = false
}
watch(
  () => data.value.username,
  () => reset(),
  { flush: 'sync' },
)

export function list(tab = '全部') {
  reset(tab)
  go('issues')
}
export function openIssue(id, activity = null, replace = false) {
  if (section.value === 'issues/' + id) return
  const fromList = ['issues', 'my-issues', 'signups'].includes(section.value)
  if (!replace) removed.value = false
  if (fromList)
    history.replaceState(
      { feedbackList: { ...listPosition(), who: data.value.username, query: { ...query.value }, y: scrollY } },
      '',
    )
  const route = 'issues/' + id
  const state = { fromIssues: fromList || (replace && history.state?.fromIssues), activity, who: data.value.username }
  if (replace) history.replaceState(state, '', '#' + route)
  else history.pushState(state, '', '#' + route)
  dialog.value = null
  section.value = route
  window.scrollTo(0, 0)
}
export function back() {
  if (history.state?.fromIssues && history.state.who === data.value.username) history.back()
  else if (issueRoute.value === 'new' && history.state?.activity && history.state.who === data.value.username)
    history.back()
  else list()
}
window.addEventListener('hashchange', () => {
  const saved = history.state?.feedbackList
  if (['issues', 'my-issues', 'signups'].includes(section.value) && saved && saved.who === data.value.username) {
    query.value = saved.query
    restorePosition(saved)
    nextTick(() => window.scrollTo(0, saved.y))
  }
})

const historyById = computed(() => {
  const map = new Map()
  for (const h of data.value.history) {
    if (!map.has(h.issue_id)) map.set(h.issue_id, [])
    map.get(h.issue_id).push(h)
  }
  return map
})
export function submitter(row) {
  const login = row.login_name || row.create_by
  return row.author && login && row.author !== login ? row.author + '（' + login + '）' : row.author || login
}
export const tickets = computed(() =>
  data.value.issues
    .filter((i) => admin || i.create_by === data.value.username)
    .map((i) => {
      const events = historyById.value.get(i.id) || []
      const last =
        events.at(-1) ||
        (i.last_id
          ? { id: i.last_id, action: i.last_action, reply_content: i.last_reply, handle_time: i.updated }
          : null)
      const exchange = events.findLast((h) =>
        ['提交', '继续追问', '补充信息', '公司回复', '请求补充'].includes(h.action),
      )
      const waiting =
        i.next_actor === '公司' && (!exchange || ['提交', '继续追问', '补充信息'].includes(exchange.action))
      const product = i.product_code || (i.product_ref ? '待核对' : '未关联')
      const productName = data.value.products.find((p) => p.code === product)?.name || i.product_ref || ''
      const productLabel = [productName, i.product_version, product === '待核对' ? '待核对' : '']
        .filter(Boolean)
        .join(' · ')
      const hit = i.hit_content || ''
      const start = Math.max(0, hit.toLowerCase().indexOf(query.value.keyword?.trim().toLowerCase() || '') - 16)
      return {
        ...i,
        events,
        last,
        snippet: hit ? i.hit_action + ' · ' + (start ? '…' : '') + hit.slice(start, start + 90) : '',
        waiting: i.waiting ?? waiting,
        product,
        productLabel,
        updated: last?.handle_time || i.create_time,
      }
    }),
)
export const ticket = computed(() => tickets.value.find((i) => String(i.id) === issueRoute.value))
export function inTab(i, tab) {
  if (tab === '待回复') return i.waiting
  if (['待我补充', '等用户补充'].includes(tab)) return i.next_actor === '用户'
  return tab === '全部' || tab === i.status
}
export function compare(a, b, sort = '最近更新') {
  const updated = sort.endsWith('更新')
  const time = updated ? 'updated' : 'create_time'
  const order =
    String(a[time]).localeCompare(String(b[time])) ||
    (updated && Number(a.last?.id || 0) - Number(b.last?.id || 0)) ||
    Number(a.id) - Number(b.id)
  return sort.startsWith('最早') ? order : -order
}
export const matches = tickets
export const results = computed(() =>
  issueRoute.value ? tickets.value.filter((i) => inTab(i, query.value.tab)) : tickets.value,
)
