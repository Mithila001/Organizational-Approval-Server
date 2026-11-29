import DOMPurify from 'dompurify'

// Client format stored as an opaque string by the current Letter API.
// The prefix distinguishes existing plain-text Letters from formatted content.
const PREFIX = 'oas-richtext-v1\n'
const tags = ['p', 'br', 'strong', 'b', 'em', 'i', 'u', 's', 'h2', 'h3', 'ul', 'ol', 'li', 'blockquote']

export function sanitizeRichText(value: string) {
  return DOMPurify.sanitize(value, { ALLOWED_TAGS: tags, ALLOWED_ATTR: [], ALLOW_DATA_ATTR: false, ALLOW_ARIA_ATTR: false })
}
export function isRichText(body: string) { return body.startsWith(PREFIX) }
export function bodyToHtml(body: string) {
  if (isRichText(body)) return sanitizeRichText(body.slice(PREFIX.length))
  const escaped = body.replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;')
  return '<p>' + escaped.replaceAll('\r\n', '\n').replaceAll('\n', '<br>') + '</p>'
}
export function encodeBody(html: string, empty: boolean) {
  // Editor output stays local until a save or review decision. Sanitize at the persistence boundary.
  return empty ? '' : PREFIX + html
}
export function normalizeBodyForSave(body: string) {
  return isRichText(body) ? PREFIX + sanitizeRichText(body.slice(PREFIX.length)) : body
}
export function hasBody(body: string) {
  if (!isRichText(body)) return !!body.trim()
  const parsed = new DOMParser().parseFromString(bodyToHtml(body), 'text/html')
  return !!parsed.body.textContent?.trim()
}
