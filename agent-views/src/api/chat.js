import { http } from '@/utils/request'
import { resolveApiUrl } from '@/config'
import { USER_ID } from '@/constants/user'

export const chatApi = {
  createSession: () => http.post(`/sessions?userId=${encodeURIComponent(USER_ID)}`),
  sessions: () => http.get(`/sessions?userId=${encodeURIComponent(USER_ID)}`),
  history: (sessionId) => http.get(
    `/sessions/history?userId=${encodeURIComponent(USER_ID)}&sessionId=${encodeURIComponent(sessionId)}&source=display`
  ),
  removeSession: (sessionId) => http.del(
    `/sessions?userId=${encodeURIComponent(USER_ID)}&sessionId=${encodeURIComponent(sessionId)}`
  ),
  stop: (sessionId) => http.post('/chat/stop', { userId: USER_ID, sessionId }),
  speech: (text, voice) => http.post('/chat/tts', { text, voice }),
  streamUrl: (sessionId, message, modelId) => {
    const params = new URLSearchParams({
      userId: USER_ID,
      sessionId,
      message,
      enableWebSearch: 'false',
      accessScope: 'sandbox',
      modelId: modelId || ''
    })
    return `${resolveApiUrl('/chat/stream')}?${params}`
  },
  confirmUrl: (sessionId, confirmed) => {
    const params = new URLSearchParams({ userId: USER_ID, sessionId, confirmed: String(confirmed) })
    return `${resolveApiUrl('/chat/confirm')}?${params}`
  }
}
