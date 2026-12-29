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

import './PermissionsPage.css'
import { Alert, Button, FormField, Select, TextInput, useToast } from 'make-you-chic-ui'
import { useMemo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useSearchParams } from 'react-router'
import { call, download } from '../../api/client'
import { toApiError, type ApiError } from '../../api/problem'
import type { OrphanPermission, PermissionSchema, Role } from '../../api/types'
import { useApi } from '../../api/useApi'
import { useWorkspace } from '../../app/workspace'
import { Page } from '../../components/Page'
import { ErrorAlert, Loadable } from '../../components/Status'
import { useSubmit } from '../../components/useSubmit'
import { OrphanPermissions } from './OrphanPermissions'
import { PermissionBulk } from './PermissionBulk'
import { PermissionTree, type Change } from './PermissionTree'
import { scopeName, visibleRows, type PermissionRow } from './permissionRows'
import { RolesImport } from './RolesImport'

/** ロールの権限の設定（ROL-020・ROL-021）。ロールは URL に含める。 */
export function PermissionsPage() {
  const { t } = useTranslation()
  const [params, setParams] = useSearchParams()
  const roles = useApi<Role[]>({ method: 'GET', path: '/api/admin/roles' })
  const orphans = useApi<OrphanPermission[]>({ method: 'GET', path: '/api/admin/roles/orphans' })
  const [text, setText] = useState('')
  const [importing, setImporting] = useState(false)
  // 取込の後に、木を読み直させる
  const [imported, setImported] = useState(0)
  const workspace = useWorkspace()
  const exporting = useSubmit()
  const role = roles.latest?.find((entry) => String(entry.id) === params.get('role'))

  return (
    <Page
      title={t('permissions.title')}
      actions={
        <>
          <Button
            size="sm"
            variant="secondary"
            loading={exporting.running}
            onClick={() => void exporting.run(() => download('/api/admin/roles/export', 'roles.yaml'))}
          >
            {t('permissions.export')}
          </Button>
          <Button size="sm" variant="secondary" onClick={() => setImporting(true)}>
            {t('permissions.import')}
          </Button>
        </>
      }
    >
      {exporting.error && <ErrorAlert error={exporting.error} />}
      <Loadable state={roles}>
        {(list) =>
          list.length === 0 ? (
            <p className="muted">{t('roles.empty')}</p>
          ) : (
            <>
              <div className="permissions-subject">
                <div className="permissions-select">
                  <FormField label={t('permissions.role')}>
                    <Select
                      value={role ? String(role.id) : ''}
                      options={[
                        { value: '', label: t('common.choose') },
                        ...list.map((entry) => ({ value: String(entry.id), label: entry.name })),
                      ]}
                      onChange={(value) => setParams(value === '' ? {} : { role: value })}
                    />
                  </FormField>
                </div>
                <div className="permissions-select">
                  <FormField label={t('permissions.search')}>
                    <TextInput value={text} onChange={setText} placeholder={t('permissions.searchPlaceholder')} />
                  </FormField>
                </div>
              </div>
              {role ? (
                <RolePermissions key={`${role.id}/${imported}`} role={role} keyword={text} />
              ) : (
                <Alert variant="info">{t('permissions.chooseRole')}</Alert>
              )}
            </>
          )
        }
      </Loadable>
      <OrphanPermissions orphans={orphans} />
      {importing && (
        <RolesImport
          onClose={() => setImporting(false)}
          onDone={() => {
            setImporting(false)
            setImported((value) => value + 1)
            roles.reload()
            orphans.reload()
            workspace.reload()
          }}
        />
      )}
    </Page>
  )
}

function RolePermissions({ role, keyword }: { role: Role; keyword: string }) {
  const { t, i18n } = useTranslation()
  const toast = useToast()
  const workspace = useWorkspace()
  const path = `/api/admin/roles/${role.id}/permissions`
  const tree = useApi<PermissionSchema[]>({ method: 'GET', path })
  const [closed, setClosed] = useState(new Set<string>())
  const [opened, setOpened] = useState(new Set<string>())
  const [selected, setSelected] = useState(new Map<string, PermissionRow>())
  const [saving, setSaving] = useState<Change | null>(null)
  const [error, setError] = useState<ApiError>()
  const rows = useMemo(
    () => visibleRows(tree.latest ?? [], { keyword, closed, opened, language: i18n.language }),
    [tree.latest, keyword, closed, opened, i18n.language],
  )

  const toggle = (row: PermissionRow) => {
    const set = row.level === 'SCHEMA' ? setClosed : setOpened
    set((previous) => {
      const next = new Set(previous)
      if (!next.delete(row.id)) next.add(row.id)
      return next
    })
  }
  const change = async (next: Change) => {
    setSaving(next)
    setError(undefined)
    try {
      await call('PUT', path, { scopes: next.rows.map((row) => row.scope), field: next.field, value: next.value })
      const [first] = next.rows
      toast.show({
        message:
          next.rows.length === 1 && first
            ? t('permissions.saved', { name: scopeName(first.scope) })
            : t('permissions.savedMany', { n: next.rows.length }),
        variant: 'success',
      })
      tree.reload()
      // 自分の作業ロールを変えたときに、メニューにもすぐ出す
      workspace.reload()
    } catch (cause) {
      setError(toApiError(cause))
    }
    setSaving(null)
  }

  return (
    <>
      {error && <ErrorAlert error={error} />}
      <Loadable state={tree}>
        {(schemas) =>
          schemas.length === 0 ? (
            <Alert variant="info">{t('permissions.notApplied')}</Alert>
          ) : rows.length === 0 ? (
            <p className="muted">{t('permissions.noMatch', { text: keyword })}</p>
          ) : (
            <PermissionTree
              rows={rows}
              saving={saving}
              isOpen={(row) => (row.level === 'SCHEMA' ? !closed.has(row.id) : opened.has(row.id))}
              onToggle={toggle}
              isSelected={(row) => selected.has(row.id)}
              onSelect={(row, on) =>
                setSelected((previous) => {
                  const next = new Map(previous)
                  if (on) next.set(row.id, row)
                  else next.delete(row.id)
                  return next
                })
              }
              onChange={(next) => void change(next)}
            />
          )
        }
      </Loadable>
      {selected.size > 0 && (
        <PermissionBulk
          count={selected.size}
          onApply={(value) => {
            void change({ rows: [...selected.values()], field: 'MAIN', value })
            setSelected(new Map())
          }}
          onClear={() => setSelected(new Map())}
        />
      )}
    </>
  )
}
