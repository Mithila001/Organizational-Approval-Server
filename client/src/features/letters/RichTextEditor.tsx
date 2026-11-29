import { useEffect } from 'react'
import { useEditor, EditorContent } from '@tiptap/react'
import StarterKit from '@tiptap/starter-kit'
import { Bold, Italic, Underline, List, ListOrdered, Heading2, Heading3, Quote, Undo2, Redo2 } from 'lucide-react'
import { IconButton } from '../../components/ui'
import { bodyToHtml, encodeBody, isRichText } from './richText'

export function LetterBody({ body }: { body: string }) {
  return isRichText(body) ? <div className="letter-prose" dangerouslySetInnerHTML={{ __html: bodyToHtml(body) }} /> : <div className="letter-prose whitespace-pre-wrap">{body || '—'}</div>
}

export function RichTextEditor({ initialBody, onChange, disabled = false }: { initialBody: string; onChange: (body: string) => void; disabled?: boolean }) {
  const editor = useEditor({
    extensions: [StarterKit.configure({ heading: { levels: [2, 3] }, link: false, code: false, codeBlock: false, horizontalRule: false })],
    content: bodyToHtml(initialBody),
    editable: !disabled,
    editorProps: { attributes: { class: 'letter-prose outline-none', 'aria-label': 'Letter body' } },
    onUpdate: ({ editor }) => onChange(encodeBody(editor.getHTML(), editor.isEmpty)),
    shouldRerenderOnTransaction: true,
  })
  useEffect(() => { editor?.setEditable(!disabled, false) }, [editor, disabled])
  if (!editor) return null
  const controls = [
    { label: 'Bold', Icon: Bold, active: editor.isActive('bold'), action: () => editor.chain().focus().toggleBold().run() },
    { label: 'Italic', Icon: Italic, active: editor.isActive('italic'), action: () => editor.chain().focus().toggleItalic().run() },
    { label: 'Underline', Icon: Underline, active: editor.isActive('underline'), action: () => editor.chain().focus().toggleUnderline().run() },
    { label: 'Heading 2', Icon: Heading2, active: editor.isActive('heading', { level: 2 }), action: () => editor.chain().focus().toggleHeading({ level: 2 }).run() },
    { label: 'Heading 3', Icon: Heading3, active: editor.isActive('heading', { level: 3 }), action: () => editor.chain().focus().toggleHeading({ level: 3 }).run() },
    { label: 'Bullet list', Icon: List, active: editor.isActive('bulletList'), action: () => editor.chain().focus().toggleBulletList().run() },
    { label: 'Numbered list', Icon: ListOrdered, active: editor.isActive('orderedList'), action: () => editor.chain().focus().toggleOrderedList().run() },
    { label: 'Quote', Icon: Quote, active: editor.isActive('blockquote'), action: () => editor.chain().focus().toggleBlockquote().run() },
    { label: 'Undo', Icon: Undo2, active: false, action: () => editor.chain().focus().undo().run() },
    { label: 'Redo', Icon: Redo2, active: false, action: () => editor.chain().focus().redo().run() },
  ]
  return <div className="letter-editor overflow-hidden rounded-md border border-line bg-surface focus-within:border-primary">
    <div className="letter-toolbar" role="group" aria-label="Letter formatting">
      {controls.map(({ label, Icon, active, action }) => <IconButton key={label} label={label} aria-pressed={active} disabled={disabled} onClick={action}><Icon size={18} /></IconButton>)}
    </div>
    <EditorContent editor={editor} />
  </div>
}
