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
import './Page.css'
import { useEffect, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'

export interface PageProps {
  title: string
  /** 見出しの前に出すもの（戻る先など） */
  before?: ReactNode
  /** 見出しのすぐ後ろに小さく出す説明 */
  note?: ReactNode
  actions?: ReactNode
  /** 残りの高さを、中の表に使わせる */
  fill?: boolean
  children: ReactNode
}

/** 1つの画面。見出しと、ブラウザの題名を決める。 */
export function Page({ title, before, note, actions, fill, children }: PageProps) {
  const { t } = useTranslation()
  useEffect(() => {
    document.title = `${title} - ${t('app.name')}`
  }, [title, t])
  return (
    <div className={`page${fill ? ' page--fill' : ''}`}>
      <div className="page-header">
        {before}
        <h1>{title}</h1>
        {note}
        {actions && <div className="page-actions">{actions}</div>}
      </div>
      {children}
    </div>
  )
}
