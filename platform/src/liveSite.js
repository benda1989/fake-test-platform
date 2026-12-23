import { nextTick } from 'vue'
import { data, fetchList, online, request, sitePreview } from './store'
import { homeWidgets } from './siteWidgets'

export const liveSite = sitePreview && new URLSearchParams(location.search).get('live') === '1'

// Start only after the authenticated preview request succeeded. Keep edits in the iframe.
export function connectPreview() {
  if (!liveSite || !data.value.site) return
  // In the detached preview, the editor owns the popup and sends the updates.
  const editor = window.parent.location.href === 'about:blank' ? window.parent.opener : window.parent
  if (!editor) return
  const cache = new Map()
  let version = 0
  async function rows(kind, options) {
    const key = kind + JSON.stringify(options)
    const saved = cache.get(key)
    if (saved && saved.until > Date.now()) return saved.result
    const result = await fetchList(kind, options, false)
    if (cache.size >= 64) cache.delete(cache.keys().next().value)
    cache.set(key, { result, until: Date.now() + 15000 })
    return result
  }
  async function receive(e) {
    if (e.source !== editor || e.origin !== location.origin || e.data?.type !== 'site-update') return
    const { config, focusId } = e.data
    const order = ++version
    try {
      const now = Date.now()
      config.banners = config.banners.filter(
        (b) => b.enabled && b.image && (!b.start || Date.parse(b.start) <= now) && (!b.end || Date.parse(b.end) > now),
      )
      const result = { ...data.value, site: config, view: { ...config, ...data.value.overrides } }
      if (online.value && !result.dashboard && config.modules.some((m) => m.visible && m.key === 'cards'))
        result.dashboard = await request('community/dashboard')
      result.homeBlocks = await homeWidgets(config, online.value, result, rows)
      if (order !== version) return
      data.value = result
      await nextTick()
      if (focusId)
        document.querySelector('[data-widget="' + CSS.escape(focusId) + '"]')?.scrollIntoView({ block: 'nearest' })
      editor.postMessage({ type: 'site-rendered' }, location.origin)
    } catch (err) {
      if (order === version) editor.postMessage({ type: 'site-rendered', error: err.message }, location.origin)
    }
  }
  window.addEventListener('message', receive)
  editor.postMessage({ type: 'site-ready' }, location.origin)
  return () => window.removeEventListener('message', receive)
}
