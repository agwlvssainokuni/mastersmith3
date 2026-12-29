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

import { Button, Modal } from 'make-you-chic-ui'
import { useTranslation } from 'react-i18next'
import type { HeldRole, UserRow } from '../../api/types'
import { useApi } from '../../api/useApi'
import { Loadable } from '../../components/Status'

/** 利用者が持つロールと、それがどこから来たか（ROL-003）。 */
export function HeldRoles({ user, onClose }: { user: UserRow; onClose: () => void }) {
  const { t } = useTranslation()
  const roles = useApi<HeldRole[]>({ method: 'GET', path: `/api/admin/users/${user.id}/roles` })
  return (
    <Modal
      open
      onClose={onClose}
      title={t('users.heldRolesOf', { name: user.displayName })}
      closeLabel={t('common.close')}
    >
      <Loadable state={roles}>
        {(list) =>
          list.length === 0 ? (
            <p className="muted">{t('users.noHeldRoles')}</p>
          ) : (
            <table className="list-table" aria-label={t('users.heldRoles')}>
              <thead>
                <tr>
                  <th>{t('roles.name')}</th>
                  <th>{t('users.heldBy')}</th>
                </tr>
              </thead>
              <tbody>
                {list.map((role) => (
                  <tr key={role.id}>
                    <td>{role.name}</td>
                    <td>
                      {[
                        role.direct && t('users.direct'),
                        role.groups.length > 0 && t('users.viaGroups', { names: role.groups.join(', ') }),
                      ]
                        .filter(Boolean)
                        .join(' / ')}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          )
        }
      </Loadable>
      <div className="button-row">
        <Button variant="secondary" onClick={onClose}>
          {t('common.close')}
        </Button>
      </div>
    </Modal>
  )
}
