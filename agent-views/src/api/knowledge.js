import { http } from '@/utils/request'

export const kbApi = {
  list: () => http.get('/kb'),
  create: (data) => http.post('/kb', data),
  update: (id, data) => http.put(`/kb/${id}`, data),
  remove: (id) => http.del(`/kb/${id}`),
  documents: (id) => http.get(`/kb/${id}/documents`),
  upload: (id, file, parseMode) => {
    const form = new FormData()
    form.append('file', file)
    return http.upload(`/kb/${id}/documents?parseMode=${encodeURIComponent(parseMode)}`, form)
  },
  reparse: (docId, parseMode) => http.post(
    `/kb/documents/${docId}/reparse?parseMode=${encodeURIComponent(parseMode)}`
  ),
  removeDocument: (docId) => http.del(`/kb/documents/${docId}`),
  document: (docId) => http.get(`/kb/documents/${docId}`),
  search: (id, payload) => http.post(`/kb/${id}/search`, payload)
}
