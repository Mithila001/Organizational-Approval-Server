import { memo, useEffect, useState } from 'react'
import { useEditor, useEditorState, EditorContent } from '@tiptap/react'
import StarterKit from '@tiptap/starter-kit'
import { Bold, Italic, Underline, List, ListOrdered, Heading2, Heading3, Quote, Undo2, Redo2 } from 'lucide-react'
import { IconButton } from '../../components/ui'
import { isMockMode } from '../../api/client'
import { bodyToHtml, encodeBody, isRichText } from './richText'

const extensions = [StarterKit.configure({ heading: { levels: [2, 3] }, link: false, code: false, codeBlock: false, horizontalRule: false })]

export const LetterBody = memo(function LetterBody({ body }: { body: string }) {
  return isMockMode && isRichText(body) ? <div className="letter-prose" dangerouslySetInnerHTML={{ __html: bodyToHtml(body) }} /> : <div className="letter-prose whitespace-pre-wrap">{body || '—'}</div>
})

export const RichTextEditor = memo(function RichTextEditor({ initialBody, onChange, disabled = false }: { initialBody: string; onChange: (body: string, hasContent: boolean) => void; disabled?: boolean }) {
  // The parent explicitly remounts the editor when loading a different saved snapshot.
  const [initialHtml] = useState(() => bodyToHtml(initialBody))
  const editor = useEditor({
    extensions,
    content: initialHtml,
    editable: !disabled,
    editorProps: { attributes: { class: 'letter-prose outline-none', 'aria-label': 'Letter body' } },
    onUpdate: ({ editor }) => {
      const hasContent = !!editor.getText().trim()
      onChange(encodeBody(editor.getHTML(), editor.isEmpty), hasContent)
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
      heading2: current?.isActive('heading', { level: 2 }) ?? false,
      heading3: current?.isActive('heading', { level: 3 }) ?? false,
      bulletList: current?.isActive('bulletList') ?? false,
      orderedList: current?.isActive('orderedList') ?? false,
      quote: current?.isActive('blockquote') ?? false,
      undo: current?.can().undo() ?? false,
      redo: current?.can().redo() ?? false,
    }),
  })
  if (!editor || !marks) return null
  const controls = [
    { label: 'Bold', Icon: Bold, active: marks.bold, action: () => editor.chain().focus().toggleBold().run() },
    { label: 'Italic', Icon: Italic, active: marks.italic, action: () => editor.chain().focus().toggleItalic().run() },
    { label: 'Underline', Icon: Underline, active: marks.underline, action: () => editor.chain().focus().toggleUnderline().run() },
    { label: 'Heading 2', Icon: Heading2, active: marks.heading2, action: () => editor.chain().focus().toggleHeading({ level: 2 }).run() },
    { label: 'Heading 3', Icon: Heading3, active: marks.heading3, action: () => editor.chain().focus().toggleHeading({ level: 3 }).run() },
    { label: 'Bullet list', Icon: List, active: marks.bulletList, action: () => editor.chain().focus().toggleBulletList().run() },
    { label: 'Numbered list', Icon: ListOrdered, active: marks.orderedList, action: () => editor.chain().focus().toggleOrderedList().run() },
    { label: 'Quote', Icon: Quote, active: marks.quote, action: () => editor.chain().focus().toggleBlockquote().run() },
    { label: 'Undo', Icon: Undo2, active: undefined, unavailable: !marks.undo, action: () => editor.chain().focus().undo().run() },
    { label: 'Redo', Icon: Redo2, active: undefined, unavailable: !marks.redo, action: () => editor.chain().focus().redo().run() },
  ]
  return <div className="letter-editor overflow-hidden rounded-md border border-line bg-surface focus-within:border-primary">
    <div className="letter-toolbar" role="group" aria-label="Letter formatting">
      {controls.map(({ label, Icon, active, unavailable, action }) => <IconButton key={label} label={label} aria-pressed={active} disabled={disabled || unavailable} onClick={action}><Icon size={18} /></IconButton>)}
    </div>
    <EditorContent editor={editor} />
  </div>
})
