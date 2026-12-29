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
import { call } from '../../api/client'
import type { Group, Member } from '../../api/types'
import { useApi } from '../../api/useApi'
import { useWorkspace } from '../../app/workspace'
import { ConfirmDialog } from '../../components/ConfirmDialog'
import { Page } from '../../components/Page'
import { Loadable } from '../../components/Status'
import { AssignDialog } from './AssignDialog'
import { NameDialog } from './NameDialog'

type Dialog = { kind: 'name'; group: Group | null } | { kind: 'members' | 'delete'; group: Group }

const PATH = '/api/admin/groups'

/** グループの管理（ROL-002）。 */
export function GroupsPage() {
  const { t } = useTranslation()
  const toast = useToast()
  const groups = useApi<Group[]>({ method: 'GET', path: PATH })
  const workspace = useWorkspace()
  const [dialog, setDialog] = useState<Dialog | null>(null)
  const close = () => setDialog(null)
  const remove = async (group: Group) => {
    await call('DELETE', `${PATH}/${group.id}`)
    toast.show({ message: t('groups.deleted', { name: group.name }), variant: 'success' })
    groups.reload()
  }
  return (
    <Page
      title={t('groups.title')}
      actions={<Button onClick={() => setDialog({ kind: 'name', group: null })}>{t('groups.add')}</Button>}
    >
      <Loadable state={groups}>
        {(list) =>
          list.length === 0 ? (
            <p className="muted">{t('groups.empty')}</p>
          ) : (
            <table className="list-table" aria-label={t('groups.title')}>
              <thead>
                <tr>
                  <th>{t('groups.name')}</th>
                  <th>{t('groups.members')}</th>
                  <th>{t('groups.roles')}</th>
                  <th aria-label={t('grid.actions')} />
                </tr>
              </thead>
              <tbody>
                {list.map((group) => {
                  const inUse = group.members > 0 || group.roles.length > 0
                  return (
                    <tr key={group.id}>
                      <td>{group.name}</td>
                      <td>{t('groups.people', { n: group.members })}</td>
                      <td>{group.roles.join(', ') || '–'}</td>
                      <td>
                        <div className="list-table-actions">
                          <Button size="sm" variant="secondary" onClick={() => setDialog({ kind: 'members', group })}>
                            {t('groups.members')}
                          </Button>
                          <Button size="sm" variant="secondary" onClick={() => setDialog({ kind: 'name', group })}>
                            {t('groups.rename')}
                          </Button>
                          <Button
                            size="sm"
                            variant="ghost"
                            disabled={inUse}
                            title={inUse ? t('groups.inUse') : undefined}
                            onClick={() => setDialog({ kind: 'delete', group })}
                          >
                            {t('groups.delete')}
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
          title={t(dialog.group === null ? 'groups.addTitle' : 'groups.renameTitle')}
          label={t('groups.name')}
          path={PATH}
          target={dialog.group}
          onClose={close}
          onSaved={(name) => {
            close()
            toast.show({
              message: t(dialog.group === null ? 'groups.created' : 'groups.renamed', { name }),
              variant: 'success',
            })
            groups.reload()
          }}
        />
      )}
      {dialog?.kind === 'members' && (
        <GroupMembers
          group={dialog.group}
          // 自分の所属が変わることもあるため、使えるロールも読み直す
          onChanged={() => {
            groups.reload()
            workspace.reload()
          }}
          onClose={close}
        />
      )}
      {dialog?.kind === 'delete' && (
        <ConfirmDialog
          title={t('groups.deleteTitle', { name: dialog.group.name })}
          confirmLabel={t('groups.delete')}
          onConfirm={() => remove(dialog.group)}
          onClose={close}
        >
          {t('groups.deleteText')}
        </ConfirmDialog>
      )}
    </Page>
  )
}

const entryOf = (member: Member) => ({
  key: String(member.id),
  name: member.displayName,
  note: member.email,
  suspended: member.suspended,
})

function GroupMembers({ group, onChanged, onClose }: { group: Group; onChanged: () => void; onClose: () => void }) {
  const { t } = useTranslation()
  const path = `${PATH}/${group.id}/members`
  const members = useApi<Member[]>({ method: 'GET', path })
  const users = useApi<Member[]>({ method: 'GET', path: '/api/admin/user-choices' })
  return (
    <AssignDialog
      title={t('groups.membersOf', { name: group.name })}
      texts={{
        current: t('groups.members'),
        nobody: t('groups.noMembers'),
        candidates: t('groups.addMembers'),
        search: t('groups.search'),
        noCandidates: t('groups.noCandidates'),
        more: (n) => t('groups.more', { n }),
        add: (n) => t('groups.addSelected', { n }),
        added: (n) => t('groups.added', { n }),
        remove: t('groups.remove'),
        removed: (name) => t('groups.removed', { name }),
      }}
      current={{ state: members, entries: (members.latest ?? []).map(entryOf) }}
      choices={{ state: users, entries: (users.latest ?? []).map(entryOf) }}
      onAdd={(keys) => call('POST', path, { userIds: keys.map(Number) })}
      onRemove={(key) => call('DELETE', `${path}/${key}`)}
      onChanged={() => {
        members.reload()
        onChanged()
      }}
      onClose={onClose}
    />
  )
}
