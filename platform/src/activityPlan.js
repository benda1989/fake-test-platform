import { ref } from 'vue'
import { activityLabel, request, toast, blocked, admin, can, confirmAction, dialog, save } from './store'

export const stages = { recruit: '招募', test: '测试', feedback: '问题与建议' }
const now = ref(Date.now())
const tick = setInterval(() => (now.value = Date.now()), 1000)
if (import.meta.hot) import.meta.hot.dispose(() => clearInterval(tick))

function local(value) {
  if (!value) return ''
  const date = new Date(Number(value))
  return new Date(date.getTime() - date.getTimezoneOffset() * 60000).toISOString().slice(0, 16)
}
export function range(row, stage) {
  return ['start', 'end'].map((edge) => local(row[stage + '_' + edge]).replace('T', ' ')).join(' 至 ')
}
export function editPlan(row) {
  const plan = { enabled: !!row.recruit_start, loginUrl: row.login_url || '' }
  for (const stage of Object.keys(stages)) {
    plan[stage + 'Start'] = local(row[stage + '_start'])
    plan[stage + 'End'] = local(row[stage + '_end'])
  }
  return plan
}
export function planPayload(form) {
  if (!form.enabled) return { enabled: false }
  const plan = { enabled: true, loginUrl: form.loginUrl.trim() }
  for (const [stage, label] of Object.entries(stages)) {
    const start = Date.parse(form[stage + 'Start']),
      end = Date.parse(form[stage + 'End'])
    if (!(start < end)) throw new Error(label + '结束时间应晚于开始时间')
    plan[stage + 'Start'] = start
    plan[stage + 'End'] = end
  }
  if (plan.testStart < plan.recruitEnd) throw new Error('测试开始时间不能早于招募结束时间')
  if (plan.feedbackStart < plan.testStart) throw new Error('问题与建议的开放时间不能早于测试开始时间')
  if (plan.feedbackEnd > plan.testEnd) throw new Error('问题与建议的结束时间不能晚于测试结束时间')
  return plan
}
export const manualStates = ['草稿', '发布', '待测试', '进行中', '结束']
export function phase(row) {
  if (!Number(row.automatic) || !row.recruit_start) return row.activity_status || row.status
  if (now.value < row.recruit_start) return '草稿'
  if (now.value < row.recruit_end) return '发布'
  if (now.value < row.test_start) return '待测试'
  return now.value < row.test_end ? '进行中' : '结束'
}
export function adminActivityLabel(row) {
  return Number(row.automatic) ? activityLabel(phase(row)) : row.status
}
export function publicActivity(row) {
  return !Number(row.withdrawn) && ['发布', '待测试', '进行中'].includes(phase(row))
}
export function inWindow(row, stage) {
  if (!row || Number(row.withdrawn)) return false
  const state = phase(row)
  if (state !== (stage === 'recruit' ? '发布' : '进行中')) return false
  if (!row.recruit_start) return stage !== 'test'
  if (stage === 'feedback' && now.value >= Number(row.test_end)) return false
  return now.value >= Number(row[stage + '_start']) && now.value < Number(row[stage + '_end'])
}
export const signupStates = ['已报名', '参与中', '已完成']
export function mayExit(row) {
  return (
    can(admin ? 'signup:manage' : 'signup:add') &&
    publicActivity(row) &&
    ['已报名', '参与中'].includes(row.participate_status || row.participation)
  )
}
export async function exitActivity(row) {
  if (!mayExit(row)) return
  const detail = dialog.value
  if (detail?.kind === 'activityInfo') dialog.value = null
  const account = row.login_name || row.user_id
  const member = row.applicant && row.applicant !== account ? row.applicant + '（' + account + '）' : account
  const target = admin ? '将「' + member + '」踢出' : '退出'
  const accepted = await confirmAction({
    title: admin ? '踢出参与者' : '退出测试活动',
    action: admin ? '踢出' : '退出',
    danger: true,
    message: '确定' + target + '「' + row.title + '」吗？报名记录和备注将被删除，历史反馈会保留。招募期内可重新报名。',
  })
  if (!accepted) {
    if (detail && !dialog.value) dialog.value = detail
    return
  }
  const signupId = row.activity_id ? row.id : row.signup_id
  const path = admin
    ? 'participation/' + signupId + '/kick'
    : 'signup/' + (row.activity_id || row.id) + '/exit?signupId=' + signupId
  await save(path, {}, 'POST', admin ? '已将「' + member + '」踢出测试活动' : '已退出测试活动')
}
export function mayEnter(row) {
  return (
    !blocked.value &&
    ['已报名', '参与中'].includes(row.participate_status || row.participation) &&
    inWindow(row, 'test')
  )
}
export async function enterTest(id) {
  const tab = window.open('about:blank', '_blank')
  if (tab) tab.opener = null
  try {
    const { url } = await request('community/activity/' + id + '/entry', {})
    if (tab) tab.location.replace(url)
    else window.location.assign(url)
  } catch (e) {
    tab?.close()
    toast(e.message)
  }
}
