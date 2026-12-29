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
import './UsersPage.css'
import { Badge, Button, Dropdown, FormField, Icon, TextInput, useToast, type MenuItem } from 'make-you-chic-ui'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useSearchParams } from 'react-router'
import { call } from '../../api/client'
import type { PageOf, UserRow } from '../../api/types'
import { useApi } from '../../api/useApi'
import { useUser } from '../../app/session'
import { ConfirmDialog } from '../../components/ConfirmDialog'
import { Page } from '../../components/Page'
import { Pager } from '../../components/Pager'
import { ErrorAlert, Loadable } from '../../components/Status'
import { useDateTime } from '../../components/useDateTime'
import { useSubmit } from '../../components/useSubmit'
import { HeldRoles } from './HeldRoles'
import { UserForm } from './UserForm'

/** 確かめてから行う操作と、その文言 */
const CONFIRMED = {
  'grant-admin': {
    title: 'users.grantTitle',
    text: 'users.grantText',
    label: 'users.grantAdmin',
    done: 'users.granted',
  },
  'revoke-admin': {
    title: 'users.revokeTitle',
    text: 'users.revokeText',
    label: 'users.revokeAdmin',
    done: 'users.revoked',
  },
  suspend: {
    title: 'users.suspendTitle',
    text: 'users.suspendText',
    label: 'users.suspend',
    done: 'users.suspendedDone',
  },
} as const
type Confirmed = keyof typeof CONFIRMED

/** 利用者の管理（USR-020〜022）。 */
export function UsersPage() {
  const { t } = useTranslation()
  const toast = useToast()
  const [params, setParams] = useSearchParams()
  const text = params.get('text') ?? ''
  const page = Math.max(1, Number(params.get('page')) || 1)
  const users = useApi<PageOf<UserRow>>({
    method: 'GET',
    path: `/api/admin/users?${new URLSearchParams({ text, page: String(page) })}`,
  })
  const [editing, setEditing] = useState<UserRow | null>(null)
  const [showing, setShowing] = useState<UserRow | null>(null)
  const [confirming, setConfirming] = useState<{ user: UserRow; operation: Confirmed } | null>(null)
  const { error, run } = useSubmit()

  const show = (nextText: string, nextPage: number) =>
    setParams({
      ...(nextText === '' ? {} : { text: nextText }),
      ...(nextPage === 1 ? {} : { page: String(nextPage) }),
    })
  const operate = async (
    user: UserRow,
    operation: Confirmed | 'resume' | 'reset-login-failures',
    done: 'users.resumed' | 'users.failuresReset' | (typeof CONFIRMED)[Confirmed]['done'],
  ) => {
    await call('POST', `/api/admin/users/${user.id}/${operation}`)
    toast.show({ message: t(done, { name: user.displayName }), variant: 'success' })
    users.reload()
  }

  return (
    <Page title={t('users.title')}>
      <SearchForm key={text} text={text} onSearch={(value) => show(value, 1)} />
      {error && <ErrorAlert error={error} />}
      <Loadable state={users}>
        {(result) =>
          result.total === 0 ? (
            <p className="muted">{t('users.empty')}</p>
          ) : (
            <>
              <UserTable
                users={result.items}
                onEdit={setEditing}
                onRoles={setShowing}
                onConfirm={(user, operation) => setConfirming({ user, operation })}
                onResume={(user) => void run(() => operate(user, 'resume', 'users.resumed'))}
                onResetFailures={(user) => void run(() => operate(user, 'reset-login-failures', 'users.failuresReset'))}
              />
              <Pager page={page} size={result.size} total={result.total} onChange={(next) => show(text, next)} />
            </>
          )
        }
      </Loadable>
      {editing && (
        <UserForm
          user={editing}
          onClose={() => setEditing(null)}
          onSaved={(name) => {
            setEditing(null)
            toast.show({ message: t('users.saved', { name }), variant: 'success' })
            users.reload()
          }}
        />
      )}
      {showing && <HeldRoles user={showing} onClose={() => setShowing(null)} />}
      {confirming && (
        <ConfirmDialog
          title={t(CONFIRMED[confirming.operation].title, { name: confirming.user.displayName })}
          confirmLabel={t(CONFIRMED[confirming.operation].label)}
          onConfirm={() => operate(confirming.user, confirming.operation, CONFIRMED[confirming.operation].done)}
          onClose={() => setConfirming(null)}
        >
          {t(CONFIRMED[confirming.operation].text)}
        </ConfirmDialog>
      )}
    </Page>
  )
}

function SearchForm({ text, onSearch }: { text: string; onSearch: (text: string) => void }) {
  const { t } = useTranslation()
  const [value, setValue] = useState(text)
  return (
    <form
      className="users-search"
      role="search"
      onSubmit={(event) => {
        event.preventDefault()
        onSearch(value.trim())
      }}
    >
      <div className="users-search-text">
        <FormField label={t('users.search')}>
          <TextInput value={value} onChange={setValue} />
        </FormField>
      </div>
      <Button type="submit" variant="secondary">
        {t('users.searchSubmit')}
      </Button>
    </form>
  )
}

interface UserTableProps {
  users: UserRow[]
  onEdit: (user: UserRow) => void
  onRoles: (user: UserRow) => void
  onConfirm: (user: UserRow, operation: Confirmed) => void
  onResume: (user: UserRow) => void
  onResetFailures: (user: UserRow) => void
}

function UserTable({ users, ...actions }: UserTableProps) {
  const { t } = useTranslation()
  const dateTime = useDateTime()
  const me = useUser()
  /** 今の状態で意味のある操作だけを並べる。自分にできない操作は、理由を添えて押せなくする */
  const menu = (user: UserRow): MenuItem[] => {
    const self = user.id === me.id ? { disabled: true, description: t('users.self') } : {}
    const items: MenuItem[] = [
      user.admin
        ? { label: t('users.revokeAdmin'), onClick: () => actions.onConfirm(user, 'revoke-admin'), ...self }
        : { label: t('users.grantAdmin'), onClick: () => actions.onConfirm(user, 'grant-admin') },
      user.suspended
        ? { label: t('users.resume'), onClick: () => actions.onResume(user) }
        : { label: t('users.suspend'), onClick: () => actions.onConfirm(user, 'suspend'), ...self },
    ]
    if (user.failureCount > 0) {
      items.push({ label: t('users.resetFailures'), onClick: () => actions.onResetFailures(user) })
    }
    return items
  }
  return (
    <table className="list-table" aria-label={t('users.title')}>
      <thead>
        <tr>
          <th>{t('profile.displayName')}</th>
          <th>{t('profile.email')}</th>
          <th>{t('users.role')}</th>
          <th>{t('users.state')}</th>
          <th>{t('users.lastLogin')}</th>
          <th>{t('users.registeredAt')}</th>
          <th aria-label={t('grid.actions')} />
        </tr>
      </thead>
      <tbody>
        {users.map((user) => (
          <tr key={user.id}>
            <td>{user.displayName}</td>
            <td>{user.email}</td>
            <td>{user.admin ? <Badge>{t('users.admin')}</Badge> : t('users.general')}</td>
            <td>
              {user.suspended ? <Badge variant="danger">{t('users.suspended')}</Badge> : t('users.active')}
              {user.lockedUntil !== null ? (
                <div className="muted">{t('users.locked', { until: dateTime(user.lockedUntil) })}</div>
              ) : (
                user.failureCount > 0 && <div className="muted">{t('users.failures', { n: user.failureCount })}</div>
              )}
            </td>
            <td className="nowrap">
              {user.lastLoginAt ? dateTime(user.lastLoginAt) : <span className="muted">{t('users.never')}</span>}
            </td>
            <td className="nowrap">{dateTime(user.registeredAt)}</td>
            <td>
              <div className="list-table-actions">
                <Button size="sm" variant="secondary" onClick={() => actions.onEdit(user)}>
                  {t('common.edit')}
                </Button>
                <Button size="sm" variant="secondary" onClick={() => actions.onRoles(user)}>
                  {t('users.heldRoles')}
                </Button>
                <Dropdown
                  placement="bottom-end"
                  trigger={
                    <Button
                      size="sm"
                      variant="secondary"
                      aria-label={t('users.operationsOf', { name: user.displayName })}
                    >
                      {t('users.operations')}
                      <Icon name="chevron-down" size={14} />
                    </Button>
                  }
                  items={menu(user)}
                />
              </div>
            </td>
          </tr>
        ))}
      </tbody>
    </table>
  )
}
