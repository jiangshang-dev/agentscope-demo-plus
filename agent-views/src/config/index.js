const withoutTrailingSlash = (value) => value.replace(/\/+$/, '')

export const APP_TITLE = import.meta.env.VITE_APP_TITLE || 'AgentScope 控制台'
export const API_BASE_URL = withoutTrailingSlash(import.meta.env.VITE_API_BASE_URL || '/api')

/** 请求与 SSE 共用同一环境地址，支持相对路径和完整 URL。 */
export function resolveApiUrl(path = '') {
  return `${API_BASE_URL}${path.startsWith('/') ? path : `/${path}`}`
}
