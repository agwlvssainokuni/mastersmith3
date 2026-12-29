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

import './AuditPage.css'
import { useTranslation } from 'react-i18next'
import type { RolesPreview } from '../../api/types'
import { detailName, valueText } from './auditText'
import { RoleChanges } from './RoleChanges'
import { ScrollList } from '../../components/ScrollList'

export interface AuditDetailViewProps {
  type: string
  detail: Record<string, unknown>
}

interface AppliedRow {
  operation: 'CREATE' | 'UPDATE' | 'DELETE'
  key: Record<string, string>
  columns?: string[]
}

/** 監査の種類ごとの項目。変える前と後は並べ、行と権限の一覧は表にする（UI-030）。 */
export function AuditDetailView({ type, detail }: AuditDetailViewProps) {
  const { t } = useTranslation()
  const { before, after, rows, roles } = detail
  const compared = before !== undefined || after !== undefined
  const plain = Object.entries(detail).filter(([name, value]) =>
    name === 'before' || name === 'after' ? false : !((name === 'rows' || name === 'roles') && Array.isArray(value)),
  )
  return (
    <>
      {plain.length > 0 && (
        <dl className="audit-detail">
          {plain.map(([name, value]) => (
            <div key={name}>
              <dt>{detailName(type, name, value, t)}</dt>
              <dd>{valueText(type, name, value, t)}</dd>
            </div>
          ))}
        </dl>
      )}
      {compared && (
        <table className="list-table" aria-label={t('audit.change')}>
          <thead>
            <tr>
              <th>{t('audit.details.before')}</th>
              <th>{t('audit.details.after')}</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td>{valueText(type, 'before', before ?? '–', t)}</td>
              <td>
                <strong>{valueText(type, 'after', after ?? '–', t)}</strong>
              </td>
            </tr>
          </tbody>
        </table>
      )}
      {Array.isArray(rows) && <AppliedRows rows={rows as AppliedRow[]} />}
      {Array.isArray(roles) && <RoleChanges roles={roles as RolesPreview['roles']} />}
    </>
  )
}

function AppliedRows({ rows }: { rows: AppliedRow[] }) {
  const { t } = useTranslation()
  const operations = { CREATE: 'added', UPDATE: 'changed', DELETE: 'deleted' } as const
  return (
    <ScrollList>
      <table className="list-table" aria-label={t('records.row')}>
        <thead>
          <tr>
            <th>{t('records.operation')}</th>
            <th>{t('audit.key')}</th>
            <th>{t('audit.columns')}</th>
          </tr>
        </thead>
        <tbody>
          {rows.map((row, index) => (
            // 主キーを書かずに足した行は、どれも同じ形になる。並びは変わらない
            // oxlint-disable-next-line react/no-array-index-key
            <tr key={index}>
              <td className="nowrap">{t(`records.states.${operations[row.operation]}`)}</td>
              <td className="mono">
                {Object.entries(row.key)
                  .map(([name, value]) => `${name}=${value}`)
                  .join(', ') || '–'}
              </td>
              <td className="mono">{row.columns?.join(', ')}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </ScrollList>
  )
}
