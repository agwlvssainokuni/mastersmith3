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
import type { LocatedError } from '../api/problem'
import { reasonText } from './problemText'
import { ScrollList } from './ScrollList'

/** 送ったファイルの中の誤りを、行と場所を付けてすべて出す（ROL-041・REC-041）。 */
export function LocatedErrors(props: {
  errors: LocatedError[]
  /** errors が途中までのときの、全部の件数 */
  total?: number | undefined
  /** 理由の文言。決めなければ、理由ごとの決まった文言 */
  describe?: (error: LocatedError) => string
}) {
  const { t } = useTranslation()
  const { errors, total = errors.length } = props
  return (
    <>
      <Alert variant="danger">{t('yaml.errorTitle', { n: total })}</Alert>
      <ScrollList>
        <table className="list-table" aria-label={t('yaml.reason')}>
          <thead>
            <tr>
              <th>{t('yaml.line')}</th>
              <th>{t('yaml.location')}</th>
              <th>{t('yaml.reason')}</th>
            </tr>
          </thead>
          <tbody>
            {errors.map((error) => (
              <tr key={`${error.line}/${error.location}/${error.reason}`}>
                <td>{error.line}</td>
                <td className="mono">{error.location}</td>
                <td>{props.describe?.(error) ?? reasonText(error.reason, t)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </ScrollList>
      {total > errors.length && <p className="muted">{t('common.more', { n: total - errors.length })}</p>}
    </>
  )
}
