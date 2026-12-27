import { useId, type ComponentProps } from 'react'
import { PasswordInput } from './PasswordInput'
import styles from './ui.module.css'

type InputProps = ComponentProps<'input'> & { label: string; error?: string }

export function Input({ id, label, error, className = '', type, 'aria-describedby': description, ...props }: InputProps) {
  const generated = useId()
  const inputId = id ?? generated
  const errorId = error ? `${inputId}-error` : undefined
  const describedBy = [description, errorId].filter(Boolean).join(' ') || undefined

  return (
    <div className={styles.field}>
      <label htmlFor={inputId}>{label}</label>
      {type === 'password' ? (
        <PasswordInput
          {...props}
          id={inputId}
          className={`${styles.input} ${className}`}
          aria-invalid={error ? true : props['aria-invalid']}
          aria-describedby={describedBy}
        />
      ) : (
        <input
          {...props}
          type={type}
          id={inputId}
          className={`${styles.input} ${className}`}
          aria-invalid={error ? true : props['aria-invalid']}
          aria-describedby={describedBy}
        />
      )}
      {error && <span id={errorId} className={styles.error} role="alert">{error}</span>}
    </div>
  )
}
