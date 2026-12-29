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

import './HomePage.css'
import { Alert, Icon, type IconName } from 'make-you-chic-ui'
import { useEffect } from 'react'
import { useTranslation } from 'react-i18next'
import { useNavigate } from 'react-router'
import type { NavigationItem } from '../api/types'
import { useUser } from '../app/session'
import { tablePath, useWorkspace } from '../app/workspace'
import { labelText } from '../components/labels'
import { Page } from '../components/Page'
import { Loadable } from '../components/Status'

interface CardEntry {
  id: string
  path: string
  title: string
  icon: IconName
  text?: string
  /** 名前を等幅で出すか */
  mono?: boolean
}

/** 業務のメニューと管理の画面を、カードで並べる（UI-004）。 */
export function HomePage() {
  const { t } = useTranslation()
  const user = useUser()
  const { workRole, navigation, reload } = useWorkspace()
  // 開くたびに読み直し、後から付いた権限をすぐに見せる
  useEffect(() => reload(), [reload])
  const admin = (
    name: 'dsl' | 'users' | 'invitations' | 'groups' | 'roles' | 'permissions' | 'audit' | 'appearance',
  ) => ({
    id: name,
    path: `/admin/${name}`,
    title: t(`${name}.title`),
    text: t(`home.${name}Text`),
  })
  return (
    <Page title={t('home.title')}>
      <h2>{t('shell.business')}</h2>
      <Loadable state={workRole}>
        {({ current }) => (
          <Loadable state={navigation}>
            {({ reason, items }) =>
              items.length > 0 ? (
                <Menu items={items} />
              ) : (
                <Empty
                  reason={current === null ? 'NO_ROLE' : (reason ?? 'NOTHING_VISIBLE')}
                  role={current?.name ?? ''}
                />
              )
            }
          </Loadable>
        )}
      </Loadable>
      {user.admin && (
        <>
          <h2>{t('shell.admin')}</h2>
          <Cards
            entries={[
              { ...admin('dsl'), icon: 'settings' },
              { ...admin('users'), icon: 'user' },
              { ...admin('invitations'), icon: 'mail' },
              { ...admin('groups'), icon: 'users' },
              { ...admin('roles'), icon: 'shield' },
              { ...admin('permissions'), icon: 'edit' },
              { ...admin('audit'), icon: 'list' },
              { ...admin('appearance'), icon: 'view' },
            ]}
          />
        </>
      )}
    </Page>
  )
}

const NEXT = { NO_ROLE: '/admin/roles', NOT_CONFIGURED: '/admin/dsl', NOTHING_VISIBLE: '/admin/permissions' }

/** 何も使えない理由と、次にすること */
function Empty({ reason, role }: { reason: keyof typeof NEXT; role: string }) {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const { admin } = useUser()
  return (
    <Alert
      variant="info"
      title={t(`home.empty.${reason}`, { role })}
      action={admin ? { label: t(`home.go.${reason}`), onClick: () => void navigate(NEXT[reason]) } : undefined}
    >
      {t(admin ? `home.next.${reason}` : `home.ask.${reason}`)}
    </Alert>
  )
}

/** 子のある項目は、見出しの下にまとめる。自分もテーブルを指していれば、その先頭に置く。 */
function Menu({ items }: { items: NavigationItem[] }) {
  const { i18n } = useTranslation()
  const textOf = (item: NavigationItem) => labelText(item.label, i18n.language, item.table?.name ?? '–')
  const cardOf = (item: NavigationItem, id: string): CardEntry[] =>
    item.table === null
      ? []
      : [
          {
            id,
            path: tablePath(item.table.schema, item.table.name),
            title: textOf(item),
            icon: item.icon ?? 'table',
            text: item.table.name,
            mono: true,
          },
        ]
  const single = items.flatMap((item, index) => (item.items.length === 0 ? cardOf(item, String(index)) : []))
  return (
    <>
      {single.length > 0 && <Cards entries={single} />}
      {items.map((item, index) => {
        if (item.items.length === 0) return null
        const own = cardOf(item, 'own')
        return (
          // 並びは DSL で決まり、画面の中では変わらない
          // oxlint-disable-next-line react/no-array-index-key
          <section key={index} className="home-group">
            <h3>{textOf(item)}</h3>
            {own.length > 0 && <Cards entries={own} />}
            <Menu items={item.items} />
          </section>
        )
      })}
    </>
  )
}

function Cards({ entries }: { entries: CardEntry[] }) {
  const navigate = useNavigate()
  return (
    <div className="home-cards">
      {entries.map((entry) => (
        <button key={entry.id} type="button" className="home-card" onClick={() => void navigate(entry.path)}>
          <span className="home-card-title">
            <Icon name={entry.icon} />
            {entry.title}
          </span>
          {entry.text && <span className={entry.mono ? 'mono muted' : 'muted'}>{entry.text}</span>}
        </button>
      ))}
    </div>
  )
}
