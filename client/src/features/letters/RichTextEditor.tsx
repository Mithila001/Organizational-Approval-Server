import { memo, useEffect, useState } from 'react'
import type { ReactNode } from 'react'
import { useEditor, useEditorState, EditorContent } from '@tiptap/react'
import StarterKit from '@tiptap/starter-kit'
import { Extension, Mark } from '@tiptap/core'
import { Dropdown, Tooltip } from 'antd'
import { Bold, Italic, Underline, Strikethrough, List, ListOrdered, Quote, Undo2, Redo2, Type, ALargeSmall, Highlighter, AlignLeft, ChevronDown } from 'lucide-react'
import { IconButton } from '../../components/ui'
import { bodyToHtml, encodeBody, hasBody, isRichText, sanitizeRichText } from './richText'

const TextFormat = Mark.create({
  name: 'letterFormat',
  addAttributes() {
    return {
      size: { default: null, parseHTML: element => [...element.classList].find(name => name.startsWith('size-')) || null, renderHTML: () => ({}) },
      color: { default: null, parseHTML: element => [...element.classList].find(name => name.startsWith('color-')) || null, renderHTML: () => ({}) },
    }
  },
  parseHTML() { return [{ tag: 'span' }] },
  renderHTML({ mark }) { return ['span', { class: [mark.attrs.size, mark.attrs.color].filter(Boolean).join(' ') }, 0] },
})
const Highlight = Mark.create({
  name: 'letterHighlight',
  addAttributes() { return { color: { default: null, parseHTML: element => [...element.classList].find(name => name.startsWith('highlight-')) || null, renderHTML: () => ({}) } } },
  parseHTML() { return [{ tag: 'mark' }] },
  renderHTML({ mark }) { return ['mark', { class: mark.attrs.color || '' }, 0] },
})
const Alignment = Extension.create({
  name: 'letterAlignment',
  addGlobalAttributes() { return [{ types: ['paragraph', 'heading'], attributes: { alignment: {
    default: null,
    parseHTML: element => [...element.classList].find(name => name.startsWith('align-')) || null,
    renderHTML: attributes => attributes.alignment ? { class: attributes.alignment } : {},
  } } }] },
})
const extensions = [StarterKit.configure({ heading: { levels: [2, 3] }, link: false, code: false, codeBlock: false, horizontalRule: false }), TextFormat, Highlight, Alignment]

export const LetterBody = memo(function LetterBody({ body }: { body: string }) {
  return isRichText(body) ? <div className="letter-prose" dangerouslySetInnerHTML={{ __html: bodyToHtml(body) }} /> : <div className="letter-prose whitespace-pre-wrap">{body || '—'}</div>
})

export const RichTextEditor = memo(function RichTextEditor({ initialBody, onChange, disabled = false }: { initialBody: string; onChange: (body: string, hasContent: boolean) => void; disabled?: boolean }) {
  // The parent explicitly remounts the editor when loading a different saved snapshot.
  const [initialHtml] = useState(() => bodyToHtml(initialBody))
  const editor = useEditor({
    extensions,
    content: initialHtml,
    editable: !disabled,
    editorProps: { attributes: { class: 'letter-prose outline-none', 'aria-label': 'Letter body' }, transformPastedHTML: sanitizeRichText },
    onUpdate: ({ editor }) => {
      const body = encodeBody(editor.getHTML(), editor.isEmpty)
      onChange(body, hasBody(body))
    },
    shouldRerenderOnTransaction: false,
  })
  useEffect(() => { editor?.setEditable(!disabled, false) }, [editor, disabled])
  const marks = useEditorState({
    editor,
    selector: ({ editor: current }) => ({
      bold: current?.isActive('bold') ?? false,
      italic: current?.isActive('italic') ?? false,
      underline: current?.isActive('underline') ?? false,
      strike: current?.isActive('strike') ?? false,
      heading2: current?.isActive('heading', { level: 2 }) ?? false,
      heading3: current?.isActive('heading', { level: 3 }) ?? false,
      bulletList: current?.isActive('bulletList') ?? false,
      orderedList: current?.isActive('orderedList') ?? false,
      quote: current?.isActive('blockquote') ?? false,
      undo: current?.can().undo() ?? false,
      redo: current?.can().redo() ?? false,
      size: current?.getAttributes('letterFormat').size || '',
      color: current?.getAttributes('letterFormat').color || '',
      highlight: current?.getAttributes('letterHighlight').color || '',
      alignment: current?.getAttributes(current.isActive('heading') ? 'heading' : 'paragraph').alignment || '',
    }),
  })
  if (!editor || !marks) return null
  const controls = [
    { label: 'Bold', Icon: Bold, active: marks.bold, action: () => editor.chain().focus().toggleBold().run() },
    { label: 'Italic', Icon: Italic, active: marks.italic, action: () => editor.chain().focus().toggleItalic().run() },
    { label: 'Underline', Icon: Underline, active: marks.underline, action: () => editor.chain().focus().toggleUnderline().run() },
    { label: 'Strikethrough', Icon: Strikethrough, active: marks.strike, action: () => editor.chain().focus().toggleStrike().run() },
    { label: 'Bullet list', Icon: List, active: marks.bulletList, action: () => editor.chain().focus().toggleBulletList().run() },
    { label: 'Numbered list', Icon: ListOrdered, active: marks.orderedList, action: () => editor.chain().focus().toggleOrderedList().run() },
    { label: 'Quote', Icon: Quote, active: marks.quote, action: () => editor.chain().focus().toggleBlockquote().run() },
    { label: 'Undo', Icon: Undo2, active: undefined, unavailable: !marks.undo, action: () => editor.chain().focus().undo().run() },
    { label: 'Redo', Icon: Redo2, active: undefined, unavailable: !marks.redo, action: () => editor.chain().focus().redo().run() },
  ]
  const formatMenu = (label: string, icon: ReactNode, value: string, options: { key: string; label: ReactNode }[], apply: (key: string) => void) => <Dropdown
    trigger={['click']}
    disabled={disabled}
    menu={{ items: options, selectable: true, selectedKeys: [value || 'default'], onClick: ({ key }) => apply(key === 'default' ? '' : key) }}
  >
    <button type="button" className="letter-toolbar-menu" aria-label={label} title={label} disabled={disabled} onMouseDown={event => event.preventDefault()}>
      {icon}<ChevronDown size={12} aria-hidden="true" />
    </button>
  </Dropdown>
  const button = ({ label, Icon, active, unavailable, action }: typeof controls[number]) => <Tooltip key={label} title={label} trigger={['hover', 'focus']} mouseEnterDelay={0.35}>
    <IconButton label={label} aria-pressed={active} disabled={disabled || unavailable} onMouseDown={event => event.preventDefault()} onClick={action}><Icon size={17} aria-hidden="true" /></IconButton>
  </Tooltip>
  const colors = (prefix: string, names: string[]) => names.map(name => ({ key: prefix + name, label: <span className="letter-color-option"><span className={'letter-color-swatch ' + prefix + name} aria-hidden="true" />{name[0].toUpperCase() + name.slice(1)}</span> }))
  return <div className="letter-editor overflow-hidden rounded-md border border-line bg-surface focus-within:border-primary">
    <div className="letter-toolbar" role="group" aria-label="Letter formatting">
      <div className="letter-toolbar-group">
        {formatMenu('Paragraph style', <Type size={17} />, marks.heading2 ? '2' : marks.heading3 ? '3' : '', [{ key: 'default', label: 'Normal text' }, { key: '2', label: 'Heading 2' }, { key: '3', label: 'Heading 3' }], key => { const chain = editor.chain().focus(); if (!key) chain.setParagraph().run(); else chain.setHeading({ level: Number(key) as 2 | 3 }).run() })}
        {formatMenu('Font size', <ALargeSmall size={18} />, marks.size, [{ key: 'default', label: 'Default size' }, ...[12, 14, 16, 18, 24].map(size => ({ key: 'size-' + size, label: size + ' px' }))], key => editor.chain().focus().setMark('letterFormat', { ...editor.getAttributes('letterFormat'), size: key || null }).run())}
      </div>
      <div className="letter-toolbar-group">{controls.slice(0, 4).map(button)}</div>
      <div className="letter-toolbar-group">
        {formatMenu('Text color', <span className={'letter-format-icon ' + (marks.color || '')}><Type size={17} /></span>, marks.color, [{ key: 'default', label: 'Default color' }, ...colors('color-', ['blue', 'green', 'red', 'purple'])], key => editor.chain().focus().setMark('letterFormat', { ...editor.getAttributes('letterFormat'), color: key || null }).run())}
        {formatMenu('Highlight', <span className={'letter-format-icon ' + (marks.highlight || '')}><Highlighter size={17} /></span>, marks.highlight, [{ key: 'default', label: 'No highlight' }, ...colors('highlight-', ['yellow', 'green', 'blue'])], key => key ? editor.chain().focus().setMark('letterHighlight', { color: key }).run() : editor.chain().focus().unsetMark('letterHighlight').run())}
      </div>
      <div className="letter-toolbar-group">
        {formatMenu('Text alignment', <AlignLeft size={17} />, marks.alignment, [{ key: 'default', label: 'Default alignment' }, ...['left', 'center', 'right', 'justify'].map(alignment => ({ key: 'align-' + alignment, label: alignment[0].toUpperCase() + alignment.slice(1) }))], key => editor.chain().focus().updateAttributes('paragraph', { alignment: key || null }).updateAttributes('heading', { alignment: key || null }).run())}
        {controls.slice(4, 7).map(button)}
      </div>
      <div className="letter-toolbar-group">{controls.slice(7).map(button)}</div>
    </div>
    <EditorContent editor={editor} />
  </div>
})
