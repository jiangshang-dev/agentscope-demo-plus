import {http} from '@/utils/request'

export const modelsApi = {
    list: (type, enabled) => {
        const params = new URLSearchParams()
        if (type) params.set('type', type)
        if (enabled !== undefined) params.set('enabled', String(enabled))
        const query = params.toString()
        return http.get(`/models${query ? `?${query}` : ''}`)
    },
    create: (data) => http.post('/models', data),
    update: (id, data) => http.put(`/models/${id}`, data),
    remove: (id) => http.del(`/models/${id}`),
    test: (id) => http.post(`/models/${id}/test`),
    setEnabled: (id, enabled) => http.post(`/models/${id}/enabled?enabled=${enabled}`),
    setDefault: (id) => http.post(`/models/${id}/default`)
}
