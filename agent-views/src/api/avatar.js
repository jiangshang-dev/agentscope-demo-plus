import { http } from '@/utils/request'

export const avatarApi = {
  list: () => http.get('/avatars'),
  detail: (id) => http.get(`/avatars/${id}`),
  upload: (file, data) => {
    const form = new FormData()
    form.append('file', file)
    form.append('name', data.name || '')
    form.append('loop', String(data.loop))
    form.append('remark', data.remark || '')
    return http.upload('/avatars', form)
  },
  pack: (file, data) => {
    const form = new FormData()
    form.append('file', file)
    form.append('actionName', data.actionName)
    form.append('exhibitId', String(data.exhibitId))
    form.append('fps', String(data.fps))
    form.append('loop', String(data.loop))
    return http.upload('/avatars/sequence/pack', form)
  },
  update: (id, data) => http.put(`/avatars/${id}`, data),
  remove: (id) => http.del(`/avatars/${id}`),
  testStorage: () => http.post('/avatars/storage/test')
}
