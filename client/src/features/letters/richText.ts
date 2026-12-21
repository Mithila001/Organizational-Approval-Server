import DOMPurify from 'dompurify'

const PREFIX = 'oas-richtext-v1\n'
const tags = ['p', 'br', 'strong', 'b', 'em', 'i', 'u', 's', 'h2', 'h3', 'ul', 'ol', 'li', 'blockquote', 'span', 'mark']
const classes: Record<string, string[]> = {
  span: ['size-12', 'size-14', 'size-16', 'size-18', 'size-24', 'color-blue', 'color-green', 'color-red', 'color-purple'],
  mark: ['highlight-yellow', 'highlight-green', 'highlight-blue'],
  p: ['align-left', 'align-center', 'align-right', 'align-justify'],
  h2: ['align-left', 'align-center', 'align-right', 'align-justify'],
  h3: ['align-left', 'align-center', 'align-right', 'align-justify'],
}

export function sanitizeRichText(value: string) {
  const html = DOMPurify.sanitize(value, { ALLOWED_TAGS: tags, ALLOWED_ATTR: ['class', 'start'], ALLOW_DATA_ATTR: false, ALLOW_ARIA_ATTR: false })
  const document = new DOMParser().parseFromString(html, 'text/html')
  document.body.querySelectorAll('[class]').forEach(element => {
    const allowed = classes[element.tagName.toLowerCase()] || []
    const retained = [...element.classList].filter(name => allowed.includes(name))
    if (retained.length) element.setAttribute('class', retained.join(' '))
    else element.removeAttribute('class')
  })
  document.body.querySelectorAll('[start]').forEach(element => {
    if (element.tagName !== 'OL' || !/^[1-9][0-9]{0,8}$/.test(element.getAttribute('start') || '')) element.removeAttribute('start')
  })
  return document.body.innerHTML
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
  const text = isRichText(body) ? new DOMParser().parseFromString(bodyToHtml(body), 'text/html').body.textContent || '' : body
  return /[^\s\p{Cf}]/u.test(text)
}
