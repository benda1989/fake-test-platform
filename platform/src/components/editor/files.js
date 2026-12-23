const prefix = '/jeecg-boot/community/'
const uuid = /^[\da-f]{8}-[\da-f]{4}-[\da-f]{4}-[\da-f]{4}-[\da-f]{12}$/i
export const imageAccept = '.jpg,.jpeg,.png,.webp'
export const attachmentAccept = '.pdf,.txt,.csv,.docx,.xlsx,.pptx,.mp4'

export function imageId(source) {
  const id = source?.startsWith('/community-file/') ? source.slice('/community-file/'.length) : ''
  return uuid.test(id) ? id : ''
}

// Private files are never addressed via a URL containing a credential.
async function request(path, { body, signal } = {}) {
  const token = sessionStorage.getItem('gg-session')
  if (!token && body) throw Error('请重新登录后上传')
  const response = await fetch(prefix + (token ? 'files' : 'public/files') + path, {
    method: body ? 'POST' : 'GET',
    headers: token ? { 'X-Access-Token': token } : {},
    cache: 'no-store',
    redirect: 'error',
    body,
    signal,
  })
  if (
    !response.ok ||
    (response.headers.get('Content-Type')?.includes('application/json') && path && !path.endsWith('/meta'))
  ) {
    const problem = await response.json().catch(() => null)
    throw Error(problem?.message || (body ? '上传失败，请检查文件后重试' : '文件不可用'))
  }
  return response
}

export async function fetchBlob(id, signal) {
  if (!uuid.test(id)) throw Error('文件编号无效')
  return (await request('/' + id, { signal })).blob()
}

export async function fetchMeta(id, signal) {
  if (!uuid.test(id)) throw Error('文件编号无效')
  const meta = await (await request('/' + id + '/meta', { signal })).json()
  if (meta.id !== id) throw Error('文件不可用')
  return meta
}

export async function upload(file, image, signal) {
  const allowed = image ? imageAccept : attachmentAccept
  const ext = file.name.slice(file.name.lastIndexOf('.')).toLowerCase()
  const limit = image ? 5 : 20
  if (!allowed.split(',').includes(ext)) throw Error('支持的格式为 ' + allowed)
  if (!file.size || file.size > limit * 1024 ** 2) throw Error('请上传非空且不超过 ' + limit + ' MB 的文件')
  const body = new FormData()
  body.append('file', file)
  const meta = await (await request('', { body, signal })).json()
  if (!uuid.test(meta.id)) throw Error(meta?.message || '上传失败，请重试')
  return meta
}

// Editor nodes and detail views own their own short-lived object URLs.
export function loadImage(img, id) {
  const task = new AbortController()
  let url
  fetchBlob(id, task.signal)
    .then((blob) => {
      if (task.signal.aborted) return
      if (!/^image\/(png|jpeg|webp)$/.test(blob.type)) throw Error('图片类型无效')
      url = URL.createObjectURL(blob)
      img.src = url
    })
    .catch(() => {
      if (!task.signal.aborted) img.alt = '图片不可用'
    })
  return () => {
    task.abort()
    if (url) URL.revokeObjectURL(url)
  }
}
