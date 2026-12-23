import { ref, shallowRef, nextTick, onUnmounted } from 'vue'

// Vue keeps control of the content while Teleport moves it between the dock and a native popup.
export function useFloatingWindow(positionKey, title, onMove) {
  const target = shallowRef(null)
  const expanded = ref(false)
  let popup
  function popupPosition() {
    try {
      const position = JSON.parse(localStorage.getItem(positionKey))
      if (Number.isSafeInteger(position?.left) && Number.isSafeInteger(position?.top)) {
        return `,left=${position.left},top=${position.top}`
      }
    } catch {
      // Browser storage may be disabled or contain invalid data.
    }
    return ''
  }
  function rememberPosition(child) {
    try {
      localStorage.setItem(positionKey, JSON.stringify({ left: child.screenX, top: child.screenY }))
    } catch {
      // Returning to the small window must still work without storage.
    }
  }

  function restore() {
    const child = popup
    if (child && !child.closed) rememberPosition(child)
    popup = null
    target.value = null
    expanded.value = false
    nextTick(() => {
      if (child && !child.closed) child.close()
      onMove?.()
    })
  }
  function maximize() {
    if (popup && !popup.closed) return popup.focus()
    popup = window.open('', '_blank', 'popup,width=1080,height=820,resizable=yes,scrollbars=yes' + popupPosition())
    expanded.value = true
    if (popup) {
      const doc = popup.document
      doc.title = title
      doc.documentElement.lang = 'zh-CN'
      const viewport = doc.createElement('meta')
      viewport.name = 'viewport'
      viewport.content = 'width=device-width, initial-scale=1'
      doc.head.append(viewport)
      document.querySelectorAll('style,link[rel="stylesheet"]').forEach((style) => {
        const copy = style.cloneNode(true)
        if (style.href) copy.href = style.href
        doc.head.append(copy)
      })
      doc.body.style.margin = '0'
      target.value = doc.body.appendChild(doc.createElement('div'))
      target.value.className = 'app'
      target.value.style.padding = '0'
      const child = popup
      child.addEventListener(
        'pagehide',
        () => {
          if (child === popup) restore()
        },
        { once: true },
      )
      child.focus()
    }

    nextTick(() => onMove?.())
  }
  function checkWindow() {
    if (popup?.closed) restore()
  }
  function closeChild() {
    if (popup && !popup.closed) {
      rememberPosition(popup)
      popup.close()
    }
  }
  window.addEventListener('pagehide', closeChild)
  onUnmounted(() => {
    window.removeEventListener('pagehide', closeChild)
    closeChild()
  })

  return { target, expanded, maximize, restore, checkWindow, focusWindow: () => popup?.focus() }
}
