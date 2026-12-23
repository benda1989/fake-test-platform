import { ref, watch } from 'vue'

// A new post or feedback draft is local to this tab, author and opening context.
// Never hydrate a draft automatically: the user checks its scope before publishing.
export function useFormDraft(form, key) {
  const pending = ref(null)
  const status = ref('')
  const initial = JSON.stringify(form)
  const fields = Object.keys(form).filter((key) => key !== 'id')
  const storageKey = 'community-draft:' + key

  function discard() {
    pending.value = null
    try {
      sessionStorage.removeItem(storageKey)
      status.value = ''
    } catch {
      status.value = '浏览器无法清除草稿'
    }
  }

  function restore() {
    const values = pending.value
    pending.value = null
    for (const key of fields) {
      if (Object.hasOwn(values, key)) form[key] = values[key]
    }
  }

  if (key) {
    try {
      const parsed = JSON.parse(sessionStorage.getItem(storageKey))
      if (parsed && typeof parsed.contentHtml === 'string' && Array.isArray(parsed.attachmentIds)) {
        pending.value = parsed
      }
    } catch {
      status.value = '浏览器无法读取草稿'
    }

    watch(form, () => {
      if (pending.value) return
      const snapshot = JSON.stringify(form)
      if (snapshot === initial || ('lastHistoryId' in form && !form.contentHtml && !form.attachmentIds.length)) return discard()
      try {
        sessionStorage.setItem(storageKey, snapshot)
        status.value = '草稿已保存在当前标签页'
      } catch {
        status.value = '浏览器无法保存草稿'
      }
    })
  }

  return { pending, status, restore, discard }
}
