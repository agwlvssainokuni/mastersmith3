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

import { Alert } from 'make-you-chic-ui'
import { useTranslation } from 'react-i18next'
import type { ApiError } from '../../api/problem'
import { ScrollList } from '../../components/ScrollList'

/** DSL の誤りを、位置・場所・説明の表にして出す（DSL-020）。説明はサーバーが今の言語で返す。 */
export function DslErrors({ error }: { error: ApiError }) {
  const { t } = useTranslation()
  const errors = error.dslErrors ?? []
  const total = error.problem.errorCount ?? errors.length
  return (
    <div className="stack">
      <Alert variant="danger">{t('dsl.errorTitle', { n: total })}</Alert>
      <ScrollList>
        <table className="list-table" aria-label={t('dsl.message')}>
          <thead>
            <tr>
              <th>{t('dsl.position')}</th>
              <th>{t('dsl.path')}</th>
              <th>{t('dsl.message')}</th>
            </tr>
          </thead>
          <tbody>
            {errors.map(({ line, column, path, message }) => (
              <tr key={`${line}:${column}/${path}/${message}`}>
                <td className="nowrap">{line === null ? '–' : `${line}:${column ?? 1}`}</td>
                <td className="mono">{path || '–'}</td>
                <td>{message}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </ScrollList>
      {total > errors.length && <p className="muted">{t('common.more', { n: total - errors.length })}</p>}
    </div>
  )
}
