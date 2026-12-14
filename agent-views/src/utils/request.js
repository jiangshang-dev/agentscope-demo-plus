import { resolveApiUrl } from '@/config'

async function request(url, options = {}) {
  const response = await fetch(resolveApiUrl(url), options)
  const text = await response.text()
  let body = null
  try {
    body = text ? JSON.parse(text) : null
  } catch {
    body = null
  }
  if (!response.ok) {
    throw new Error((body && (body.message || body.error)) || `HTTP ${response.status}`)
  }
  if (body && typeof body.code !== 'undefined') {
    if (body.code !== 0) throw new Error(body.message || '请求失败')
    return body.data
  }
  return body
}

const jsonHeaders = { 'Content-Type': 'application/json' }

export const http = {
  get: (url) => request(url),
  post: (url, data) => request(url, {
    method: 'POST',
    headers: data === undefined ? {} : jsonHeaders,
    body: data === undefined ? undefined : JSON.stringify(data)
  }),
  put: (url, data) => request(url, { method: 'PUT', headers: jsonHeaders, body: JSON.stringify(data) }),
  del: (url) => request(url, { method: 'DELETE' }),
  upload: (url, form) => request(url, { method: 'POST', body: form })
}

export default http
