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
import { Button, Checkbox, useToast } from 'make-you-chic-ui'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { call } from '../../api/client'
import type { OrphanPermission } from '../../api/types'
import type { Loaded } from '../../api/useApi'
import { ConfirmDialog } from '../../components/ConfirmDialog'
import { ErrorAlert } from '../../components/Status'
import { permissionText } from './permissionText'

/** 適用中の DSL に無い名前への設定（ROL-021）。無ければ何も出さない。 */
export function OrphanPermissions({ orphans }: { orphans: Loaded<OrphanPermission[]> }) {
  const { t } = useTranslation()
  const toast = useToast()
  const [selected, setSelected] = useState(new Set<number>())
  const [confirming, setConfirming] = useState(false)
  if (orphans.error) return <ErrorAlert error={orphans.error} onRetry={orphans.reload} />
  const list = orphans.latest ?? []
  if (list.length === 0) return null
  const toggle = (id: number, on: boolean) =>
    setSelected((previous) => {
      const next = new Set(previous)
      if (on) next.add(id)
      else next.delete(id)
      return next
    })
  return (
    <section className="stack">
      <h2>{t('permissions.orphansTitle')}</h2>
      <p className="muted">{t('permissions.orphansText')}</p>
      <table className="list-table" aria-label={t('permissions.orphansTitle')}>
        <colgroup>
          <col style={{ width: 48 }} />
        </colgroup>
        <thead>
          <tr>
            <th aria-label={t('permissions.select', { name: '' })} />
            <th>{t('permissions.role')}</th>
            <th>{t('permissions.target')}</th>
            <th>{t('permissions.setting')}</th>
          </tr>
        </thead>
        <tbody>
          {list.map((orphan) => (
            <tr key={orphan.id}>
              <td>
                <Checkbox
                  aria-label={t('permissions.orphanSelect', { role: orphan.role, scope: orphan.scope })}
                  checked={selected.has(orphan.id)}
                  onChange={(on) => toggle(orphan.id, on)}
                />
              </td>
              <td>{orphan.role}</td>
              <td className="mono">{orphan.scope}</td>
              <td>{permissionText(orphan, t)}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <div>
        <Button size="sm" variant="secondary" disabled={selected.size === 0} onClick={() => setConfirming(true)}>
          {t('permissions.orphanDelete', { n: selected.size })}
        </Button>
      </div>
      {confirming && (
        <ConfirmDialog
          title={t('permissions.orphanConfirmTitle', { n: selected.size })}
          confirmLabel={t('groups.delete')}
          onConfirm={async () => {
            await call('POST', '/api/admin/roles/orphans/delete', { ids: [...selected] })
            toast.show({ message: t('permissions.orphansDeleted', { n: selected.size }), variant: 'success' })
            setSelected(new Set())
            orphans.reload()
          }}
          onClose={() => setConfirming(false)}
        >
          {t('permissions.orphanConfirmText')}
        </ConfirmDialog>
      )}
    </section>
  )
}
