/*
 * Copyright 2026 agwlvssainokuni
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
import { Button, Modal } from 'make-you-chic-ui'
import { useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { toApiError, type ApiError } from '../api/problem'
import { ErrorAlert } from './Status'

export interface ConfirmDialogProps {
  title: string
  children: ReactNode
  confirmLabel: string
  onConfirm: () => Promise<void>
  onClose: () => void
}

/** 元に戻せない操作の前の確かめ（UI-005）。出すときだけ置く。 */
export function ConfirmDialog({ title, children, confirmLabel, onConfirm, onClose }: ConfirmDialogProps) {
  const { t } = useTranslation()
  const [running, setRunning] = useState(false)
  const [error, setError] = useState<ApiError>()
  const confirm = async () => {
    setRunning(true)
    setError(undefined)
    try {
      await onConfirm()
      onClose()
    } catch (cause) {
      setError(toApiError(cause))
      setRunning(false)
    }
  }
  return (
    <Modal
      open
      onClose={onClose}
      title={title}
      size="sm"
      role="alertdialog"
      closeLabel={t('common.close')}
      closeOnBackdropClick={false}
    >
      <div className="stack">
        <div className="stack">{children}</div>
        {error && <ErrorAlert error={error} />}
      </div>
      <div className="button-row">
        <Button variant="secondary" onClick={onClose}>
          {t('common.cancel')}
        </Button>
        <Button variant="danger" loading={running} onClick={() => void confirm()}>
          {confirmLabel}
        </Button>
      </div>
    </Modal>
  )
}
