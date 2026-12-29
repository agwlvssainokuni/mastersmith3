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
import './Status.css'
import { Alert } from 'make-you-chic-ui'
import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import type { ApiError } from '../api/problem'
import type { Loaded } from '../api/useApi'
import { problemText } from './problemText'

export function Loading({ label }: { label?: string }) {
  const { t } = useTranslation()
  return (
    <div className="loading" role="status">
      <span className="loading-spinner" aria-hidden="true" />
      {label ?? t('common.loading')}
    </div>
  )
}

/** 失敗の知らせ。番号（traceId）で、サーバーの記録と照らせる。 */
export function ErrorAlert({ error, onRetry }: { error: ApiError; onRetry?: () => void }) {
  const { t } = useTranslation()
  const { title, detail } = problemText(error, t)
  return (
    <Alert variant="danger" title={title} action={onRetry && { label: t('common.retry'), onClick: onRetry }}>
      {detail}
      {error.problem.traceId && <div className="muted">{t('common.traceId', { id: error.problem.traceId })}</div>}
    </Alert>
  )
}

/** 読み込み中・失敗・読めた後を、どの画面でも同じ形で出し分ける（UI-005）。 */
export function Loadable<T>({ state, children }: { state: Loaded<T>; children: (data: T) => ReactNode }) {
  if (state.error) return <ErrorAlert error={state.error} onRetry={state.reload} />
  const data = state.data ?? state.latest
  return data === undefined ? <Loading /> : <>{children(data)}</>
}
