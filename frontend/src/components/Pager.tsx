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
import './Pager.css'
import { Button, Select, TextInput } from 'make-you-chic-ui'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'

export interface PagerProps {
  page: number
  size: number
  total: number
  /** 選べる1ページの行数。無ければ選ばせない */
  sizes?: number[]
  onChange: (page: number, size: number) => void
}

/** 一覧のページ送り。 */
export function Pager({ page, size, total, sizes, onChange }: PagerProps) {
  const { t, i18n } = useTranslation()
  const pages = Math.max(1, Math.ceil(total / size))
  const number = (value: number) => value.toLocaleString(i18n.language)
  const from = (page - 1) * size + 1
  const to = Math.min(page * size, total)
  return (
    <div className="pager">
      <span>
        {total === 0
          ? t('records.zero')
          : t('records.range', { from: number(Math.min(from, total)), to: number(to), total: number(total) })}
      </span>
      {sizes && (
        <span className="pager-size">
          <span>{t('records.size')}</span>
          <span className="pager-size-select">
            <Select
              aria-label={t('records.size')}
              value={String(size)}
              options={sizes.map((value) => ({ value: String(value), label: String(value) }))}
              onChange={(value) => onChange(1, Number(value))}
            />
          </span>
        </span>
      )}
      {(sizes || pages > 1) && (
        <span className="pager-page">
          <Button size="sm" variant="secondary" disabled={page <= 1} onClick={() => onChange(1, size)}>
            {t('records.first')}
          </Button>
          <Button size="sm" variant="secondary" disabled={page <= 1} onClick={() => onChange(page - 1, size)}>
            {t('records.previous')}
          </Button>
          <PageInput key={page} page={page} pages={pages} onChange={(value) => onChange(value, size)} />
          <span>{t('records.pageOf', { pages: number(pages) })}</span>
          <Button size="sm" variant="secondary" disabled={page >= pages} onClick={() => onChange(page + 1, size)}>
            {t('records.next')}
          </Button>
          <Button size="sm" variant="secondary" disabled={page >= pages} onClick={() => onChange(pages, size)}>
            {t('records.last')}
          </Button>
        </span>
      )}
    </div>
  )
}

function PageInput({ page, pages, onChange }: { page: number; pages: number; onChange: (page: number) => void }) {
  const { t } = useTranslation()
  const [text, setText] = useState(String(page))
  const commit = () => {
    const value = Number(text)
    if (Number.isInteger(value) && value >= 1) {
      if (value !== page) onChange(Math.min(value, pages))
    } else {
      setText(String(page))
    }
  }
  return (
    <span className="pager-page-input">
      <TextInput
        aria-label={t('records.page')}
        inputMode="numeric"
        value={text}
        onChange={setText}
        onBlur={commit}
        onKeyDown={(event) => {
          if (event.key === 'Enter') commit()
        }}
      />
    </span>
  )
}
