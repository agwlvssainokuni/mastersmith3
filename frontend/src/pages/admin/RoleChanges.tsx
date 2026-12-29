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

import { useTranslation } from 'react-i18next'
import type { RolesPreview } from '../../api/types'
import { permissionText } from './permissionText'
import { ScrollList } from '../../components/ScrollList'

/** 取込で変わる（変わった）権限の一覧。取込の確かめと、監査の詳細で使う。 */
export function RoleChanges({ roles }: { roles: RolesPreview['roles'] }) {
  const { t } = useTranslation()
  const shown = roles.filter((role) => role.action === 'CREATE' || role.changes.length > 0)
  if (shown.length === 0) return null
  return (
    <ScrollList>
      <table className="list-table" aria-label={t('yaml.kind')}>
        <thead>
          <tr>
            <th>{t('yaml.role')}</th>
            <th>{t('yaml.kind')}</th>
            <th>{t('yaml.target')}</th>
            <th>{t('yaml.before')}</th>
            <th>{t('yaml.after')}</th>
          </tr>
        </thead>
        <tbody>
          {shown.flatMap((role) => {
            const name = role.action === 'CREATE' ? `${role.name} ${t('yaml.creates')}` : role.name
            // 権限の無いロールを作るだけでも、作ることが分かるようにする
            if (role.changes.length === 0) {
              return [
                <tr key={role.name}>
                  <td>{name}</td>
                  <td colSpan={4}>–</td>
                </tr>,
              ]
            }
            return role.changes.map((change) => (
              <tr key={`${role.name}/${change.scope}`}>
                <td>{name}</td>
                <td className="nowrap">{t(`yaml.kinds.${change.kind}`)}</td>
                <td className="mono">{change.scope}</td>
                <td>{permissionText(change.before, t)}</td>
                <td>{permissionText(change.after, t)}</td>
              </tr>
            ))
          })}
        </tbody>
      </table>
    </ScrollList>
  )
}
