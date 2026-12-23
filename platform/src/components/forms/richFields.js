import { plainText, textToHtml } from '../editor/sanitize'

const templates = {
  产品问题: ['问题描述', '复现步骤', '实际结果', '预期结果', '测试环境'],
  改进建议: ['使用场景', '当前痛点', '改进方案', '预期收益'],
  测试反馈: ['测试环境', '测试步骤', '测试结果', '发现的问题', '优化建议'],
}

export function templateHtml(type) {
  return templates[type].map((name) => '<p><strong>' + name + '</strong></p><p></p>').join('')
}

export const attachments = (row) => row.attachment_ids?.split(',').filter(Boolean) || []

export function editorFields(kind) {
  const full = (label, limit) => ({ label, limit, key: 'content' })
  const light = (label, limit, key = 'content') => ({ label, limit, key, compact: true })
  switch (kind) {
    case 'post':
      return [full('详细内容', 5000)]
    case 'issue':
      return [full('详细内容', 1000)]
    case 'activity':
      return [full('测试内容', 500), light('参与要求', 500, 'requirement'), light('测试安排', 500, 'arrangement')]
    default:
      return []
  }
}

// New replies and feedback start empty, even when the parent has rich text and attachments.
export function prepareEditors(form, fields, row) {
  for (const { key } of fields) {
    form[key + 'Html'] = row?.[key + '_html'] || textToHtml(form[key] || '')
  }
  if (fields.length) form.attachmentIds = row ? attachments(row) : []
}

export function richPayload(kind, form, fields) {
  const body = { ...form }
  for (const { key, limit, label } of fields) {
    const value = plainText(form[key + 'Html']).trim()
    if (!/[^\p{Z}\p{C}]/u.test(value)) throw new Error('请填写必填内容（' + label + '）')
    if (value.length > limit) throw new Error(label + '最多 ' + limit + ' 字')
    if (kind === 'issue' && Object.values(templates).some((parts) => parts.join('') === value.replace(/\s/g, ''))) {
      throw new Error('请填写模板中的具体内容后再提交')
    }
    body[kind === 'detail' ? 'remark' : key] = value
  }
  return body
}
