import DOMPurify from 'dompurify'
import { imageId } from './files'

const rules = {
  ALLOWED_TAGS:
    'p br strong b em i u s strike del h1 h2 h3 h4 h5 h6 hr ul ol li blockquote code mark sub sup pre table thead tbody tfoot tr th td img a'.split(
      ' ',
    ),
  ALLOWED_ATTR: ['src', 'alt', 'href'],
  ALLOW_DATA_ATTR: false,
  ALLOW_ARIA_ATTR: false,
  RETURN_DOM_FRAGMENT: true,
}

export function allowedLink(url) {
  return /^https?:\/\/[^/\s]\S*$/i.test(url) && URL.canParse(url)
}

export function sanitized(html) {
  const fragment = DOMPurify.sanitize(html || '', rules)
  for (const el of fragment.querySelectorAll('[src],img')) {
    if (el.tagName !== 'IMG') el.removeAttribute('src')
    else if (!imageId(el.getAttribute('src'))) el.remove()
  }
  for (const el of fragment.querySelectorAll('[href]')) {
    if (el.tagName !== 'A' || !allowedLink(el.getAttribute('href'))) el.removeAttribute('href')
    else {
      el.target = '_blank'
      el.rel = 'noopener noreferrer nofollow'
    }
  }
  return fragment
}

export function cleanHtml(html) {
  const template = document.createElement('template')
  template.content.append(sanitized(html))
  return template.innerHTML
}

export function textToHtml(text) {
  const p = document.createElement('p')
  p.textContent = text || ''
  return p.outerHTML.replace(/\r?\n/g, '<br>')
}

export function plainText(html) {
  const blocks = /^(P|H[1-6]|LI|BLOCKQUOTE|PRE|HR|TH|TD|TR)$/
  let result = ''
  function line() {
    if (result && !result.endsWith('\n')) result += '\n'
  }
  function read(node) {
    if (node.nodeType === Node.TEXT_NODE) result += node.textContent
    else if (node.nodeName === 'BR') result += '\n'
    else {
      const block = blocks.test(node.nodeName)
      if (block) line()
      node.childNodes.forEach(read)
      if (block) line()
    }
  }
  read(sanitized(html))
  return result.replaceAll('\u00a0', ' ').trim()
}
