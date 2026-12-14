import { http } from '@/utils/request'

export const mcpApi = {
  list: () => http.get('/mcp'),
  options: () => http.get('/mcp/options'),
  create: (data) => http.post('/mcp', data),
  update: (id, data) => http.put(`/mcp/${id}`, data),
  remove: (id) => http.del(`/mcp/${id}`),
  setEnabled: (id, enabled) => http.post(`/mcp/${id}/enabled?enabled=${enabled}`),
  test: (id) => http.post(`/mcp/${id}/test`),
  tools: (id) => http.get(`/mcp/${id}/tools`)
}
