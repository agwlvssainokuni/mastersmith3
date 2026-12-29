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

import '../admin/PermissionsPage.css'
import { Alert, Icon } from 'make-you-chic-ui'
import { useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import type { Label, MainLevel, MyPermissions, MySchema, MyTable } from '../../api/types'
import { useApi } from '../../api/useApi'
import { labelText } from '../../components/labels'
import { Page } from '../../components/Page'
import { Loadable } from '../../components/Status'

/** 今の作業ロールでできること（ROL-032）。設定そのものは見せない。 */
export function MyPermissionsPage() {
  const { t } = useTranslation()
  const permissions = useApi<MyPermissions>({ method: 'GET', path: '/api/me/permissions' })
  return (
    <Page title={t('myPermissions.title')}>
      <Loadable state={permissions}>
        {({ role, schemas }) =>
          role === null ? (
            <Alert variant="info">{t('myPermissions.noRole')}</Alert>
          ) : schemas.length === 0 ? (
            <Alert variant="info">{t('myPermissions.notApplied')}</Alert>
          ) : (
            <>
              <p>{t('myPermissions.intro', { role: role.name })}</p>
              <Tree schemas={schemas} />
            </>
          )
        }
      </Loadable>
    </Page>
  )
}

function Tree({ schemas }: { schemas: MySchema[] }) {
  const { t } = useTranslation()
  const [opened, setOpened] = useState(new Set<string>())
  const toggle = (id: string) =>
    setOpened((previous) => {
      const next = new Set(previous)
      if (!next.delete(id)) next.add(id)
      return next
    })
  const switched = (value: boolean) => t(value ? 'permissions.allow' : 'permissions.deny')
  return (
    <div className="permissions-tree">
      <table aria-label={t('myPermissions.title')}>
        <colgroup>
          <col />
          <col style={{ width: 140 }} />
          <col style={{ width: 140 }} />
          <col style={{ width: 140 }} />
        </colgroup>
        <thead>
          <tr>
            <th>{t('permissions.target')}</th>
            <th>{t('myPermissions.can')}</th>
            <th>{t('permissions.create')}</th>
            <th>{t('permissions.delete')}</th>
          </tr>
        </thead>
        <tbody>
          {schemas.flatMap((schema) => [
            <tr key={schema.name} className="permissions-schema">
              <Name name={schema.name} label={schema.label} depth={0} />
              <Main value={schema.main} />
              <td>{switched(schema.create)}</td>
              <td>{switched(schema.delete)}</td>
            </tr>,
            ...schema.tables.flatMap((table: MyTable) => {
              const id = JSON.stringify([schema.name, table.name])
              const open = opened.has(id)
              return [
                <tr key={id}>
                  <Name name={table.name} label={table.label} depth={1}>
                    <button
                      type="button"
                      className="permissions-toggle"
                      aria-expanded={open}
                      aria-label={t('permissions.toggle', { name: table.name })}
                      onClick={() => toggle(id)}
                    >
                      <Icon name="chevron-down" size={14} />
                    </button>
                  </Name>
                  <Main value={table.main} />
                  <td>{switched(table.create)}</td>
                  <td>{switched(table.delete)}</td>
                </tr>,
                ...(open ? table.columns : []).map((column) => (
                  <tr key={`${id}/${column.name}`}>
                    <Name name={column.name} label={column.label} depth={2} />
                    <Main value={column.main} />
                    <td />
                    <td />
                  </tr>
                )),
              ]
            }),
          ])}
        </tbody>
      </table>
    </div>
  )
}

function Name(props: { name: string; label: Label; depth: number; children?: ReactNode }) {
  const { i18n } = useTranslation()
  const { name, label, depth, children } = props
  const text = labelText(label, i18n.language, name)
  return (
    <td>
      <div className="permissions-name" style={{ paddingLeft: depth * 20 }}>
        {children ?? <span className="permissions-indent" />}
        <span className="permissions-label" title={text}>
          {text}
        </span>
        {text !== name && <span className="mono muted permissions-label permissions-note">{name}</span>}
      </div>
    </td>
  )
}

function Main({ value }: { value: MainLevel }) {
  const { t } = useTranslation()
  return (
    <td>
      <span className={`permissions-level permissions-level--${value.toLowerCase()}`}>
        {t(`permissions.level.${value}`)}
      </span>
    </td>
  )
}
