import { Input as AntInput, Select as AntSelect, Tooltip } from 'antd'
import { CircleHelp } from 'lucide-react'
import { useId, useState } from 'react'
import type { InputHTMLAttributes, ReactNode, SelectHTMLAttributes, TextareaHTMLAttributes } from 'react'

export type FieldOptions = {
  label: string
  error?: string
  helperText?: string
  hint?: string
  hideLabel?: boolean
}
type FieldFrameProps = FieldOptions & { id: string; required?: boolean; children: ReactNode; select?: boolean }

function FieldFrame({ id, label, required, error, helperText, hint, hideLabel, children, select }: FieldFrameProps) {
  const [hintOpen, setHintOpen] = useState(false)
  return <div className="grid min-w-0 gap-1.5">
    <div className={'flex min-w-0 items-center gap-1.5 ' + (hideLabel ? 'sr-only' : '')}>
      <label htmlFor={id} onClick={select ? e => e.preventDefault() : undefined} className="text-[length:var(--font-label)] font-medium">{label}{required && <span aria-hidden="true" className="ml-0.5 text-danger">*</span>}</label>
      {hint && !hideLabel && <Tooltip title={hint} open={hintOpen} onOpenChange={setHintOpen} trigger={['hover', 'focus', 'click']}><button type="button" className="ui-field-hint" aria-label={'Help for ' + label} aria-describedby={id + '-hint'} onKeyDown={e => { if (e.key === 'Escape') setHintOpen(false) }}><CircleHelp size={15} /></button></Tooltip>}
    </div>
    {children}
    {hint && <span id={id + '-hint'} className="sr-only">{hint}</span>}
    {error ? <p id={id + '-error'} className="text-xs text-danger" role="alert">{error}</p> : helperText && <p id={id + '-help'} className="text-xs leading-relaxed text-muted">{helperText}</p>}
  </div>
}
function describedBy(id: string, options: FieldOptions, existing?: string) {
  return [existing, options.error ? id + '-error' : options.helperText ? id + '-help' : undefined, options.hint ? id + '-hint' : undefined].filter(Boolean).join(' ') || undefined
}

export function Input({ label, id, error, helperText, hint, hideLabel, className = '', required, 'aria-describedby': description, ...props }: Omit<InputHTMLAttributes<HTMLInputElement>, 'size' | 'color'> & FieldOptions) {
  const generatedId = useId()
  const fieldId = id || generatedId
  const options = { label, error, helperText, hint, hideLabel }
  return <FieldFrame id={fieldId} required={required} {...options}>
    <AntInput autoComplete="off" {...props} id={fieldId} required={required} className={className} status={error?'error':undefined} aria-invalid={error ? true : props['aria-invalid']} aria-describedby={describedBy(fieldId, options, description)} />
  </FieldFrame>
}

export function Select({ label, id, error, helperText, hint, hideLabel, className = '', required, 'aria-describedby': description, children, ...props }: SelectHTMLAttributes<HTMLSelectElement> & FieldOptions) {
  const generatedId = useId()
  const fieldId = id || generatedId
  const options = { label, error, helperText, hint, hideLabel }
  return <FieldFrame id={fieldId} required={required} select {...options}>
    <select autoComplete="off" {...props} id={fieldId} required={required} className={'ui-field ' + className} aria-invalid={error ? true : props['aria-invalid']} aria-describedby={describedBy(fieldId, options, description)}>{children}</select>
  </FieldFrame>
}

// The active application uses controlled values, not fabricated native change events.
export function ChoiceField({label,id,error,helperText,hint,hideLabel,required,disabled,value,options,onChange,className,popupMatchSelectWidth}: FieldOptions & {
  id?:string;required?:boolean;disabled?:boolean;value:string;popupMatchSelectWidth?:boolean
  options:{value:string;label:ReactNode;disabled?:boolean}[]
  onChange:(value:string)=>void;className?:string
}) {
  const generatedId=useId(),fieldId=id||generatedId
  const fieldOptions={label,error,helperText,hint,hideLabel}
  return <FieldFrame id={fieldId} required={required} {...fieldOptions}>
    <AntSelect<string> autoComplete="off" id={fieldId} aria-label={label} aria-required={required} aria-invalid={!!error}
      aria-describedby={describedBy(fieldId,fieldOptions)} status={error?'error':undefined}
      className={className} style={{width:'100%'}} disabled={disabled} value={value} popupMatchSelectWidth={popupMatchSelectWidth}
      options={options} onChange={onChange}/>
  </FieldFrame>
}

export function Textarea({ label, id, error, helperText, hint, hideLabel, className = '', required, 'aria-describedby': description, ...props }: TextareaHTMLAttributes<HTMLTextAreaElement> & FieldOptions) {
  const generatedId = useId()
  const fieldId = id || generatedId
  const options = { label, error, helperText, hint, hideLabel }
  return <FieldFrame id={fieldId} required={required} {...options}>
    <AntInput.TextArea autoComplete="off" {...props} id={fieldId} required={required} className={'min-h-20 resize-y ' + className} status={error?'error':undefined} aria-invalid={error ? true : props['aria-invalid']} aria-describedby={describedBy(fieldId, options, description)} />
  </FieldFrame>
}
