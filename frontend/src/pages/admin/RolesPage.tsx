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

import { Button, useToast } from 'make-you-chic-ui'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useNavigate } from 'react-router'
import { call } from '../../api/client'
import type { Assignments, Group, Member, Role } from '../../api/types'
import { useApi } from '../../api/useApi'
import { useWorkspace } from '../../app/workspace'
import { ConfirmDialog } from '../../components/ConfirmDialog'
import { Page } from '../../components/Page'
import { Loadable } from '../../components/Status'
import { AssignDialog, type Entry } from './AssignDialog'
import { NameDialog } from './NameDialog'

type Dialog = { kind: 'name'; role: Role | null } | { kind: 'assign' | 'delete'; role: Role }

const PATH = '/api/admin/roles'

/** ロールと、その割り当て（ROL-003）。 */
export function RolesPage() {
  const { t } = useTranslation()
  const toast = useToast()
  const navigate = useNavigate()
  const roles = useApi<Role[]>({ method: 'GET', path: PATH })
  const workspace = useWorkspace()
  const [dialog, setDialog] = useState<Dialog | null>(null)
  const close = () => setDialog(null)
  /** 自分のロールが変わることもあるため、上のバーとメニューも読み直す */
  const reload = () => {
    roles.reload()
    workspace.reload()
  }
  const remove = async (role: Role) => {
    await call('DELETE', `${PATH}/${role.id}`)
    toast.show({ message: t('roles.deleted', { name: role.name }), variant: 'success' })
    reload()
  }
  return (
    <Page
      title={t('roles.title')}
      actions={<Button onClick={() => setDialog({ kind: 'name', role: null })}>{t('roles.add')}</Button>}
    >
      <Loadable state={roles}>
        {(list) =>
          list.length === 0 ? (
            <p className="muted">{t('roles.empty')}</p>
          ) : (
            <table className="list-table" aria-label={t('roles.title')}>
              <thead>
                <tr>
                  <th>{t('roles.name')}</th>
                  <th>{t('roles.users')}</th>
                  <th>{t('roles.groups')}</th>
                  <th aria-label={t('grid.actions')} />
                </tr>
              </thead>
              <tbody>
                {list.map((role) => {
                  const inUse = role.users + role.groups > 0
                  return (
                    <tr key={role.id}>
                      <td>{role.name}</td>
                      <td>{t('groups.people', { n: role.users })}</td>
                      <td>{t('roles.groupCount', { n: role.groups })}</td>
                      <td>
                        <div className="list-table-actions">
                          <Button size="sm" variant="secondary" onClick={() => setDialog({ kind: 'assign', role })}>
                            {t('roles.assign')}
                          </Button>
                          <Button
                            size="sm"
                            variant="secondary"
                            onClick={() => void navigate(`/admin/permissions?role=${role.id}`)}
                          >
                            {t('roles.permissions')}
                          </Button>
                          <Button size="sm" variant="secondary" onClick={() => setDialog({ kind: 'name', role })}>
                            {t('roles.rename')}
                          </Button>
                          <Button
                            size="sm"
                            variant="ghost"
                            disabled={inUse}
                            title={inUse ? t('roles.inUse') : undefined}
                            onClick={() => setDialog({ kind: 'delete', role })}
                          >
                            {t('roles.delete')}
                          </Button>
                        </div>
                      </td>
                    </tr>
                  )
                })}
              </tbody>
            </table>
          )
        }
      </Loadable>
      {dialog?.kind === 'name' && (
        <NameDialog
          title={t(dialog.role === null ? 'roles.addTitle' : 'roles.renameTitle')}
          label={t('roles.name')}
          path={PATH}
          target={dialog.role}
          onClose={close}
          onSaved={(name) => {
            close()
            toast.show({
              message: t(dialog.role === null ? 'roles.created' : 'roles.renamed', { name }),
              variant: 'success',
            })
            reload()
          }}
        />
      )}
      {dialog?.kind === 'assign' && <RoleAssignments role={dialog.role} onChanged={reload} onClose={close} />}
      {dialog?.kind === 'delete' && (
        <ConfirmDialog
          title={t('roles.deleteTitle', { name: dialog.role.name })}
          confirmLabel={t('roles.delete')}
          onConfirm={() => remove(dialog.role)}
          onClose={close}
        >
          {t('roles.deleteText')}
        </ConfirmDialog>
      )}
    </Page>
  )
}

const userEntry = (user: Member): Entry => ({
  key: `USER/${user.id}`,
  name: user.displayName,
  note: user.email,
  suspended: user.suspended,
})

const idsOf = (keys: string[], type: 'USER' | 'GROUP') =>
  keys.filter((key) => key.startsWith(`${type}/`)).map((key) => Number(key.slice(type.length + 1)))

function RoleAssignments({ role, onChanged, onClose }: { role: Role; onChanged: () => void; onClose: () => void }) {
  const { t } = useTranslation()
  const path = `${PATH}/${role.id}/assignments`
  const assigned = useApi<Assignments>({ method: 'GET', path })
  const users = useApi<Member[]>({ method: 'GET', path: '/api/admin/user-choices' })
  const groups = useApi<Group[]>({ method: 'GET', path: '/api/admin/groups' })
  const groupEntry = (group: { id: number; name: string }): Entry => ({
    key: `GROUP/${group.id}`,
    name: group.name,
    mark: t('roles.group'),
  })
  return (
    <AssignDialog
      title={t('roles.assignmentsOf', { name: role.name })}
      texts={{
        current: t('roles.assigned'),
        nobody: t('roles.nobody'),
        candidates: t('roles.candidates'),
        search: t('roles.search'),
        noCandidates: t('roles.noCandidates'),
        more: (n) => t('roles.more', { n }),
        add: (n) => t('roles.assignSelected', { n }),
        added: (n) => t('roles.assignedDone', { n }),
        remove: t('groups.remove'),
        removed: (name) => t('roles.unassigned', { name }),
      }}
      current={{
        state: assigned,
        entries: [...(assigned.latest?.groups ?? []).map(groupEntry), ...(assigned.latest?.users ?? []).map(userEntry)],
      }}
      inherited={{
        title: t('roles.viaGroups'),
        entries: (assigned.latest?.viaGroups ?? []).map(({ user, groups: names }) => ({
          ...userEntry(user),
          note: t('roles.viaGroupsNote', { email: user.email, groups: names.join(', ') }),
        })),
      }}
      choices={{
        state: users.error ? users : groups.error || groups.latest === undefined ? groups : users,
        entries: [...(groups.latest ?? []).map(groupEntry), ...(users.latest ?? []).map(userEntry)],
      }}
      onAdd={(keys) => call('POST', path, { userIds: idsOf(keys, 'USER'), groupIds: idsOf(keys, 'GROUP') })}
      onRemove={(key) => call('DELETE', `${path}/${key}`)}
      onChanged={() => {
        assigned.reload()
        onChanged()
      }}
      onClose={onClose}
    />
  )
}
