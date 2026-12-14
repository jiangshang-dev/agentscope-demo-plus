import { marked } from 'marked'

export function renderMarkdown(text) {
  if (!text) return ''
  try {
    return marked.parse(text, { gfm: true, breaks: true })
  } catch {
    return String(text).replace(/</g, '&lt;')
  }
}
