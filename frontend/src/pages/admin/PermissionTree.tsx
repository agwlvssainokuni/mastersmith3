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
import { Checkbox, Icon, Select } from 'make-you-chic-ui'
import type { TFunction } from 'i18next'
import { useTranslation } from 'react-i18next'
import type { Effective, MainLevel } from '../../api/types'
import { scopeAt, scopeName, type PermissionRow } from './permissionRows'

export interface Change {
  rows: PermissionRow[]
  field: 'MAIN' | 'CREATE' | 'DELETE'
  /** 未設定に戻すときは null */
  value: string | null
}

export interface PermissionTreeProps {
  rows: PermissionRow[]
  /** 保存している途中の変更。届くまで、選んだ値を見せておく */
  saving: Change | null
  isOpen: (row: PermissionRow) => boolean
  onToggle: (row: PermissionRow) => void
  isSelected: (row: PermissionRow) => boolean
  onSelect: (row: PermissionRow, selected: boolean) => void
  onChange: (change: Change) => void
}

const LEVELS: MainLevel[] = ['NONE', 'READ', 'FULL']
const DEPTH = { SCHEMA: 0, TABLE: 1, COLUMN: 2 }
const MARK = { primaryKey: 'PK', foreignKey: 'FK' }

/** 実効の値が、どの設定から来たか */
function sourceText(row: PermissionRow, { level }: Effective<unknown>, t: TFunction): string {
  if (level === null) return t('permissions.sourceNone')
  if (level === row.level) return t('permissions.sourceSelf')
  return t('permissions.sourceOwn', { level: t(`permissions.scope.${level}`), name: scopeAt(row.scope, level) })
}

/** スキーマ → テーブル → 列の木。設定した値と、実効の値を並べる（ROL-020）。 */
export function PermissionTree(props: PermissionTreeProps) {
  const { t } = useTranslation()
  return (
    <div className="permissions-tree">
      <table aria-label={t('permissions.title')}>
        <colgroup>
          <col style={{ width: 40 }} />
          <col />
          <col style={{ width: 178 }} />
          <col style={{ width: 84 }} />
          <col style={{ width: 220 }} />
          <col style={{ width: 108 }} />
          <col style={{ width: 108 }} />
        </colgroup>
        <thead>
          <tr>
            <th aria-label={t('permissions.select', { name: '' })} />
            <th>{t('permissions.target')}</th>
            <th>{t('permissions.setting')}</th>
            <th>{t('permissions.effective')}</th>
            <th>{t('permissions.source')}</th>
            <th>{t('permissions.create')}</th>
            <th>{t('permissions.delete')}</th>
          </tr>
        </thead>
        <tbody>
          {props.rows.map((row) => (
            <Row key={row.id} {...props} row={row} />
          ))}
        </tbody>
      </table>
    </div>
  )
}

function Row({ row, saving, ...props }: PermissionTreeProps & { row: PermissionRow }) {
  const { t } = useTranslation()
  const name = scopeName(row.scope)
  const change = (field: Change['field'], value: string) =>
    props.onChange({ rows: [row], field, value: value === '' ? null : value })
  /** 画面に見せる値。保存の途中なら、選んだ値 */
  const shown = (field: Change['field'], stored: string) =>
    saving?.field === field && saving.rows.some((entry) => entry.id === row.id) ? (saving.value ?? '') : stored
  const auxiliary = (
    field: 'CREATE' | 'DELETE',
    value: boolean | null | undefined,
    effective: Effective<'ALLOW' | 'DENY'> | undefined,
    label: string,
  ) =>
    value !== undefined && (
      <>
        <Select
          aria-label={label}
          value={shown(field, value === null ? '' : value ? 'ALLOW' : 'DENY')}
          options={[
            { value: '', label: t('permissions.unsetShort') },
            { value: 'ALLOW', label: t('permissions.allow') },
            { value: 'DENY', label: t('permissions.deny') },
          ]}
          onChange={(next) => change(field, next)}
        />
        {/* 未設定でも許可になることだけを知らせる。何も出ていなければ不許可 */}
        {value === null && effective?.value === 'ALLOW' && (
          <span className="muted permissions-effective" title={sourceText(row, effective, t)}>
            {t('permissions.effectiveOf', { value: t('permissions.allow') })}
          </span>
        )}
      </>
    )
  return (
    <tr className={row.level === 'SCHEMA' ? 'permissions-schema' : undefined}>
      <td>
        {row.level !== 'SCHEMA' && (
          <Checkbox
            aria-label={t('permissions.select', { name })}
            checked={props.isSelected(row)}
            onChange={(on) => props.onSelect(row, on)}
          />
        )}
      </td>
      <td>
        <div className="permissions-name" style={{ paddingLeft: DEPTH[row.level] * 20 }}>
          {row.expandable ? (
            <button
              type="button"
              className="permissions-toggle"
              aria-expanded={props.isOpen(row)}
              aria-label={t('permissions.toggle', { name })}
              onClick={() => props.onToggle(row)}
            >
              <Icon name="chevron-down" size={14} />
            </button>
          ) : (
            <span className="permissions-indent" />
          )}
          <span className="mono permissions-label" title={row.name}>
            {row.name}
          </span>
          {row.marks.map((mark) => (
            <span key={mark} className="key-mark" title={t(`permissions.${mark}`)}>
              {MARK[mark]}
            </span>
          ))}
          {row.view && <span className="key-mark">{t('permissions.view')}</span>}
          {row.label && (
            <span className="muted permissions-label permissions-note" title={row.label}>
              {row.label}
            </span>
          )}
        </div>
      </td>
      <td>
        <Select
          aria-label={t('permissions.mainOf', { name })}
          value={shown('MAIN', row.main ?? '')}
          options={[
            { value: '', label: t('permissions.unset') },
            ...LEVELS.map((level) => ({ value: level, label: t(`permissions.level.${level}`) })),
          ]}
          onChange={(value) => change('MAIN', value)}
        />
      </td>
      <td>
        <span className={`permissions-level permissions-level--${row.effective.value.toLowerCase()}`}>
          {t(`permissions.level.${row.effective.value}`)}
        </span>
      </td>
      <td className="muted">{sourceText(row, row.effective, t)}</td>
      <td>{auxiliary('CREATE', row.create, row.effectiveCreate, t('permissions.createOf', { name }))}</td>
      <td>{auxiliary('DELETE', row.delete, row.effectiveDelete, t('permissions.deleteOf', { name }))}</td>
    </tr>
  )
}
