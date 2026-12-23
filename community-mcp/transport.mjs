const maxBytes = 64 * 1024
export async function readJson(url) {
  const res = await fetch(url, {
    redirect: 'error',
    signal: AbortSignal.timeout(3000),
    headers: { Accept: 'application/json' },
  })
  if (!res.ok || Number(res.headers.get('content-length')) > maxBytes) {
    await res.body?.cancel()
    throw new Error(res.status === 404 ? 'not_found' : 'unavailable')
  }
  const chunks = []
  let size = 0
  for await (const chunk of res.body) {
    size += chunk.length
    if (size > maxBytes) throw new Error('too_large')
    chunks.push(chunk)
  }
  return JSON.parse(Buffer.concat(chunks).toString('utf8'))
}
