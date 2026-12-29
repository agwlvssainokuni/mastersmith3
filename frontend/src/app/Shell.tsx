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

import {
  AppShell,
  Button,
  Dropdown,
  Icon,
  useTheme,
  useToast,
  type IconName,
  type SidebarNavItem,
  type SidebarNavSection,
} from 'make-you-chic-ui'
import { useCallback, useMemo, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Outlet, useLocation, useNavigate } from 'react-router'
import { call } from '../api/client'
import { toApiError } from '../api/problem'
import type { Navigation, NavigationItem, RoleRef, WorkRole } from '../api/types'
import { useApi } from '../api/useApi'
import { labelText } from '../components/labels'
import { problemText } from '../components/problemText'
import { savePreferences, useAppliedPreferences, type Preferences } from './preferences'
import { useUser } from './session'
import { tablePath, WorkspaceContext, type Workspace } from './workspace'

/** 子のある項目の ID を、下の段まで集める */
const groupIds = (items: SidebarNavItem[]): string[] =>
  items.flatMap(({ id, children = [] }) => (children.length > 0 ? [id, ...groupIds(children)] : []))

/** ログインの後の画面の枠（UI-001・UI-002）。 */
export function Shell() {
  const { t, i18n } = useTranslation()
  const user = useUser()
  const navigate = useNavigate()
  const { pathname, key: locationKey } = useLocation()
  const toast = useToast()
  const { theme } = useTheme()
  useAppliedPreferences(user)

  const workRole = useApi<WorkRole>({ method: 'GET', path: '/api/me/work-role' })
  const navigation = useApi<Navigation>({ method: 'GET', path: '/api/me/navigation' })
  /** 作業ロールを切り替えた回数。変わるたびに、開いている画面を作り直す */
  const [generation, setGeneration] = useState(0)
  const [switchedAt, setSwitchedAt] = useState<string | null>(null)
  /** 閉じたメニュー。はじめはすべて開き、今いる場所が見えるようにする */
  const [closedMenus, setClosedMenus] = useState(new Set<string>())
  const asks = useRef(new Set<() => Promise<boolean>>())
  const guard = useCallback((ask: () => Promise<boolean>) => {
    asks.current.add(ask)
    return () => void asks.current.delete(ask)
  }, [])
  const { reload: reloadRole } = workRole
  const { reload: reloadNavigation } = navigation
  const reload = useCallback(() => {
    reloadRole()
    reloadNavigation()
  }, [reloadRole, reloadNavigation])
  const workspace = useMemo<Workspace>(
    () => ({ workRole, navigation, switchedAt, reload, guard }),
    [workRole, navigation, switchedAt, reload, guard],
  )

  const item = (href: string, label: string, icon: IconName, id = href): SidebarNavItem => ({
    id,
    label,
    icon,
    href,
    current: href === '/' ? pathname === '/' : pathname === href || pathname.startsWith(`${href}/`),
    onClick: (event) => {
      if (event.metaKey || event.ctrlKey || event.shiftKey) return
      event.preventDefault()
      void navigate(href)
    },
  })
  /** DSL のメニュー（ROL-031）。同じテーブルが2か所にあってもよいように、場所を ID に使う */
  const menu = (entries: NavigationItem[], prefix: string): SidebarNavItem[] =>
    entries.map(({ label, icon, table, items }, index) => {
      const id = `${prefix}/${index}`
      const text = labelText(label, i18n.language, table?.name ?? '–')
      const children = items.length > 0 ? { children: menu(items, id) } : {}
      return table === null
        ? { id, label: text, icon: icon ?? 'folder', ...children }
        : { ...item(tablePath(table.schema, table.name), text, icon ?? 'table', id), ...children }
    })

  const sections: SidebarNavSection[] = [
    {
      id: 'business',
      heading: t('shell.business'),
      items: [item('/', t('home.title'), 'home'), ...menu(navigation.latest?.items ?? [], 'menu')],
    },
  ]
  if (user.admin) {
    sections.push({
      id: 'admin',
      heading: t('shell.admin'),
      items: [
        item('/admin/dsl', t('dsl.title'), 'settings'),
        item('/admin/users', t('users.title'), 'user'),
        item('/admin/invitations', t('invitations.title'), 'mail'),
        item('/admin/groups', t('groups.title'), 'users'),
        item('/admin/roles', t('roles.title'), 'shield'),
        item('/admin/permissions', t('permissions.title'), 'edit'),
        item('/admin/audit', t('audit.title'), 'list'),
        item('/admin/appearance', t('appearance.title'), 'view'),
      ],
    })
  }

  const attempt = async (work: () => Promise<void>) => {
    try {
      await work()
    } catch (error) {
      toast.show({ message: problemText(toApiError(error), t).title, variant: 'danger' })
    }
  }
  const save = (changes: Partial<Preferences>) => void attempt(() => savePreferences(changes))
  const switchRole = (role: RoleRef) =>
    attempt(async () => {
      for (const ask of asks.current) {
        // 未反映の変更があれば、1つずつ確かめる
        // oxlint-disable-next-line no-await-in-loop
        if (!(await ask())) return
      }
      await call('PUT', '/api/me/work-role', { roleId: role.id })
      setSwitchedAt(locationKey)
      setGeneration((value) => value + 1)
      reload()
      toast.show({ message: t('shell.roleSwitched', { name: role.name }), variant: 'success' })
    })

  const { current = null, roles = [] } = workRole.latest ?? {}
  const groups = groupIds(sections.flatMap(({ items }) => items))
  return (
    <WorkspaceContext value={workspace}>
      <AppShell
        navSections={sections}
        navExpandedIds={new Set(groups.filter((id) => !closedMenus.has(id)))}
        onNavExpandedChange={(opened) => setClosedMenus(new Set(groups.filter((id) => !opened.has(id))))}
        navLabels={{
          navigationLabel: t('shell.navigation'),
          expandGroup: (label) => t('shell.expand', { label }),
          collapseGroup: (label) => t('shell.collapse', { label }),
          containsCurrent: (label) => t('shell.containsCurrent', { label }),
        }}
        topbarLabels={{
          expandSidebar: t('shell.expandSidebar'),
          collapseSidebar: t('shell.collapseSidebar'),
          userMenu: (name) => t('shell.userMenu', { name }),
        }}
        logo={
          <button type="button" className="app-name" onClick={() => void navigate('/')}>
            {t('app.name')}
          </button>
        }
        topbarStart={
          current === null ? undefined : roles.length === 1 ? (
            <span className="app-role">
              <span className="muted">{t('shell.workRole')}</span>
              {current.name}
            </span>
          ) : (
            <Dropdown
              trigger={
                <Button variant="secondary" size="sm">
                  <span className="app-role">
                    <span className="muted">{t('shell.workRole')}</span>
                    {current.name}
                    <Icon name="chevron-down" size={14} />
                  </span>
                </Button>
              }
              items={roles.map((role) => ({
                label: role.name,
                description: role.id === current.id ? t('shell.currentRole') : undefined,
                onClick: () => {
                  if (role.id !== current.id) void switchRole(role)
                },
              }))}
            />
          )
        }
        user={{ name: user.displayName }}
        userMenuItems={[
          { label: t('preferences.title'), onClick: () => void navigate('/me/preferences') },
          { label: t('password.title'), onClick: () => void navigate('/me/password') },
          { label: t('myPermissions.title'), onClick: () => void navigate('/me/permissions') },
          {
            label: theme === 'dark' ? t('shell.lightTheme') : t('shell.darkTheme'),
            onClick: () => save({ theme: theme === 'dark' ? 'light' : 'dark' }),
          },
          {
            label: t('shell.otherLanguage'),
            onClick: () => save({ language: user.language === 'ja' ? 'en' : 'ja' }),
          },
          { label: t('shell.logout'), onClick: () => void navigate('/logout') },
        ]}
      >
        <Outlet key={generation} />
      </AppShell>
    </WorkspaceContext>
  )
}
