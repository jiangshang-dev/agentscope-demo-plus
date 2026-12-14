import { http } from '@/utils/request'
import { resolveApiUrl } from '@/config'
import { USER_ID } from '@/constants/user'

function appSessionQuery(preview, sessionId) {
  const params = new URLSearchParams({ userId: USER_ID, preview: String(Boolean(preview)) })
  if (sessionId) params.set('sessionId', sessionId)
  return params.toString()
}

export const appsApi = {
  list: (keyword, published) => {
    const params = new URLSearchParams()
    if (keyword) params.set('keyword', keyword)
    if (published !== undefined && published !== null && published !== '') {
      params.set('published', String(published))
    }
    const query = params.toString()
    return http.get(`/apps${query ? `?${query}` : ''}`)
  },
  create: (data) => http.post('/apps', data),
  detail: (id) => http.get(`/apps/${id}`),
  update: (id, data) => http.put(`/apps/${id}`, data),
  remove: (id) => http.del(`/apps/${id}`),
  publish: (id, published) => http.post(`/apps/${id}/publish?published=${Boolean(published)}`),
  copy: (id) => http.post(`/apps/${id}/copy`),
  demo: (id, preview = false) => http.get(`/apps/${id}/demo?preview=${Boolean(preview)}`),
  createSession: (id, preview = false) => http.post(`/apps/${id}/sessions?${appSessionQuery(preview)}`),
  sessions: (id, preview = false) => http.get(`/apps/${id}/sessions?${appSessionQuery(preview)}`),
  history: (id, sessionId, preview = false) => http.get(
    `/apps/${id}/sessions/history?${appSessionQuery(preview, sessionId)}`
  ),
  removeSession: (id, sessionId, preview = false) => http.del(
    `/apps/${id}/sessions?${appSessionQuery(preview, sessionId)}`
  ),
  streamUrl: (id, sessionId, message, preview = false) => {
    const params = new URLSearchParams(appSessionQuery(preview, sessionId))
    params.set('message', message)
    return `${resolveApiUrl(`/apps/${id}/chat/stream`)}?${params}`
  },
  confirmUrl: (id, sessionId, confirmed, preview = false) => {
    const params = new URLSearchParams(appSessionQuery(preview, sessionId))
    params.set('confirmed', String(Boolean(confirmed)))
    return `${resolveApiUrl(`/apps/${id}/chat/confirm`)}?${params}`
  },
  stop: (id, sessionId, preview = false) => http.post(
    `/apps/${id}/chat/stop?preview=${Boolean(preview)}`,
    { userId: USER_ID, sessionId }
  )
}
