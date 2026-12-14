import { http } from '@/utils/request'
import { resolveApiUrl } from '@/config'

export const workflowApi = {
  list: () => http.get('/workflows'),
  detail: (id) => http.get(`/workflows/${id}`),
  create: (data) => http.post('/workflows', data),
  update: (id, data) => http.put(`/workflows/${id}`, data),
  remove: (id) => http.del(`/workflows/${id}`),
  setEnabled: (id, enabled) => http.post(`/workflows/${id}/enabled?enabled=${enabled}`),
  run: (id, input) => http.post(`/workflows/${id}/run`, { input }),
  chat: (id, input, history) => http.post(`/workflows/${id}/chat`, { input, history }),
  chatStreamUrl: (id, input, history) => {
    const params = new URLSearchParams({ input, history: JSON.stringify(history || []) })
    return `${resolveApiUrl(`/workflows/${id}/chat/stream`)}?${params}`
  }
}
