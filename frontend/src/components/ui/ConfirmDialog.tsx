import { useEffect, useId, useState } from 'react'
import styles from './ui.module.css'

export interface PendingConfirm {
  title: string
  message: string
  confirmLabel?: string
  cancelLabel?: string
  tone?: 'danger' | 'primary'
  onConfirm: () => Promise<void> | void
}

export interface ConfirmDialogProps {
  open: boolean
  title: string
  message: string
  confirmLabel?: string
  cancelLabel?: string
  tone?: 'danger' | 'primary'
  busy?: boolean
  onConfirm: () => Promise<void> | void
  onCancel: () => void
}

export function ConfirmDialog({
  open,
  title,
  message,
  confirmLabel = 'Xác nhận',
  cancelLabel = 'Hủy',
  tone = 'primary',
  busy = false,
  onConfirm,
  onCancel,
}: ConfirmDialogProps) {
  const titleId = useId()
  const descId = useId()
  const [submitting, setSubmitting] = useState(false)
  const isBusy = busy || submitting

  useEffect(() => {
    if (!open) return
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape' && !isBusy) {
        onCancel()
      }
    }
    window.addEventListener('keydown', handleKeyDown)
    return () => window.removeEventListener('keydown', handleKeyDown)
  }, [open, isBusy, onCancel])

  if (!open) return null

  const handleConfirm = async () => {
    if (isBusy) return
    setSubmitting(true)
    try {
      await onConfirm()
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <div
      className={styles.confirmOverlay}
      role="dialog"
      aria-modal="true"
      aria-labelledby={titleId}
      aria-describedby={descId}
      onClick={() => {
        if (!isBusy) onCancel()
      }}
    >
      <div className={styles.confirmWindow} onClick={e => e.stopPropagation()}>
        <div className={styles.confirmHeader}>
          <h2 id={titleId} className={styles.confirmTitle}>{title}</h2>
          <button
            type="button"
            className={styles.confirmClose}
            onClick={onCancel}
            disabled={isBusy}
            aria-label="Đóng"
          >
            ×
          </button>
        </div>
        <div className={styles.confirmBody}>
          <p id={descId} className={styles.confirmMessage}>{message}</p>
        </div>
        <div className={styles.confirmFooter}>
          <button
            type="button"
            className={styles.confirmBtnCancel}
            onClick={onCancel}
            disabled={isBusy}
          >
            {cancelLabel}
          </button>
          <button
            type="button"
            className={tone === 'danger' ? styles.confirmBtnDanger : styles.confirmBtnPrimary}
            onClick={() => void handleConfirm()}
            disabled={isBusy}
          >
            {isBusy ? 'Đang xử lý...' : confirmLabel}
          </button>
        </div>
      </div>
    </div>
  )
}
