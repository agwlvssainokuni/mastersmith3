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
import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import type { DslMenu, DslPreview, DslSchemaDiff } from '../../api/types'
import { labelText } from '../../components/labels'
import { ScrollList } from '../../components/ScrollList'

/** プレビューの中身（DSL-031）。要約・警告・差・メニュー。 */
export function DslPreviewView({ preview }: { preview: DslPreview }) {
  const { t } = useTranslation()
  const { summary, warnings } = preview
  const { missingLabels, missingLabelCount } = summary
  return (
    <div className="stack">
      <p>{t('dsl.summary', { tables: summary.tables, views: summary.views, columns: summary.columns })}</p>
      {warnings.length > 0 && (
        <Alert variant="warning" title={t('dsl.warnings', { n: warnings.length })}>
          <p>{t('dsl.warningsText')}</p>
          <ul className="dsl-list">
            {warnings.map(({ kind, path, message }) => (
              <li key={`${kind}/${path}`}>
                {path && <span className="mono">{path}</span>} {message}
              </li>
            ))}
          </ul>
        </Alert>
      )}
      {missingLabelCount > 0 && (
        <Details title={t('dsl.missingLabels', { n: missingLabelCount })}>
          <ul className="dsl-list">
            {missingLabels.map(({ path, language }) => (
              <li key={`${path}/${language}`}>
                <span className="mono">{path}</span> {t(`profile.languages.${language}`)}
              </li>
            ))}
          </ul>
          {missingLabelCount > missingLabels.length && (
            <p className="muted">{t('common.more', { n: missingLabelCount - missingLabels.length })}</p>
          )}
        </Details>
      )}
      <Details title={t('dsl.menus')} open>
        {summary.menus.length === 0 ? (
          <Alert variant="warning">{t('dsl.noMenus')}</Alert>
        ) : (
          <MenuTree menus={summary.menus} />
        )}
      </Details>
      <Details title={t('dsl.diff')} open>
        {preview.applied ? <Diff schemas={preview.diff} /> : <p className="muted">{t('dsl.firstApply')}</p>}
      </Details>
    </div>
  )
}

function Details({ title, open, children }: { title: string; open?: boolean; children: ReactNode }) {
  return (
    <details className="dsl-details" open={open}>
      <summary>{title}</summary>
      {children}
    </details>
  )
}

function MenuTree({ menus }: { menus: DslMenu[] }) {
  const { i18n } = useTranslation()
  return (
    <ul className="dsl-menus">
      {menus.map((menu, index) => (
        // 並びはプレビューの内容で決まり、画面の中では変わらない
        // oxlint-disable-next-line react/no-array-index-key
        <li key={index}>
          {labelText(menu.label, i18n.language, menu.table?.name ?? '–')}{' '}
          {menu.table && (
            <span className="mono muted">
              {menu.table.schema}.{menu.table.name}
            </span>
          )}
          {menu.items.length > 0 && <MenuTree menus={menu.items} />}
        </li>
      ))}
    </ul>
  )
}

function Diff({ schemas }: { schemas: DslSchemaDiff[] }) {
  const { t } = useTranslation()
  const rows = schemas.flatMap((schema) => [
    ...(schema.change === 'UNCHANGED' || schema.change === 'CHANGED'
      ? []
      : [{ path: schema.name, change: schema.change, items: [] as string[] }]),
    ...schema.tables.flatMap((table) => [
      ...(table.change === 'CHANGED' && table.items.length === 0
        ? []
        : [{ path: `${schema.name}.${table.name}`, change: table.change, items: table.items }]),
      ...table.columns.map((column) => ({
        path: `${schema.name}.${table.name}.${column.name}`,
        change: column.change,
        items: column.items,
      })),
    ]),
  ])
  const changed = rows.filter((row) => row.change !== 'UNCHANGED')
  if (changed.length === 0) return <p className="muted">{t('dsl.noDiff')}</p>
  return (
    <ScrollList>
      <table className="list-table" aria-label={t('dsl.diff')}>
        <thead>
          <tr>
            <th>{t('dsl.change')}</th>
            <th>{t('dsl.target')}</th>
            <th>{t('dsl.items')}</th>
          </tr>
        </thead>
        <tbody>
          {changed.map(({ path, change, items }) => (
            <tr key={path}>
              <td className="nowrap">{t(`dsl.changes.${change}`)}</td>
              <td className="mono">{path}</td>
              <td className="mono">{items.join(', ')}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </ScrollList>
  )
}
