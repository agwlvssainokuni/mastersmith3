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
import type { RouteObject } from 'react-router'
import { AppearancePage } from '../pages/admin/AppearancePage'
import { AuditPage } from '../pages/admin/AuditPage'
import { DslPage } from '../pages/admin/DslPage'
import { GroupsPage } from '../pages/admin/GroupsPage'
import { InvitationsPage } from '../pages/admin/InvitationsPage'
import { PermissionsPage } from '../pages/admin/PermissionsPage'
import { RolesPage } from '../pages/admin/RolesPage'
import { UsersPage } from '../pages/admin/UsersPage'
import { RecordsPage } from '../pages/data/records/RecordsPage'
import { HomePage } from '../pages/HomePage'
import { LoginPage } from '../pages/LoginPage'
import { LogoutPage } from '../pages/LogoutPage'
import { MyPermissionsPage } from '../pages/me/MyPermissionsPage'
import { PasswordPage } from '../pages/me/PasswordPage'
import { PreferencesPage } from '../pages/me/PreferencesPage'
import { RegisterPage } from '../pages/RegisterPage'
import { ResetPasswordPage, ResetRequestPage } from '../pages/ResetPages'
import { CrashPage, NotFoundPage } from '../pages/StatusPages'
import { AdminOnly, SignedIn } from './guards'
import { Shell } from './Shell'

/** 画面の一覧（UI-003） */
export const routes: RouteObject[] = [
  {
    errorElement: <CrashPage />,
    children: [
      { path: '/login', element: <LoginPage /> },
      { path: '/logout', element: <LogoutPage /> },
      { path: '/register', element: <RegisterPage /> },
      { path: '/password-reset/request', element: <ResetRequestPage /> },
      { path: '/password-reset', element: <ResetPasswordPage /> },
      {
        element: (
          <SignedIn>
            <Shell />
          </SignedIn>
        ),
        children: [
          {
            errorElement: <CrashPage />,
            children: [
              { path: '/', element: <HomePage /> },
              { path: '/me/preferences', element: <PreferencesPage /> },
              { path: '/me/password', element: <PasswordPage /> },
              { path: '/me/permissions', element: <MyPermissionsPage /> },
              { path: '/data/:schema/:table', element: <RecordsPage /> },
              {
                path: '/admin',
                element: <AdminOnly />,
                children: [
                  { path: 'dsl', element: <DslPage /> },
                  { path: 'users', element: <UsersPage /> },
                  { path: 'invitations', element: <InvitationsPage /> },
                  { path: 'groups', element: <GroupsPage /> },
                  { path: 'roles', element: <RolesPage /> },
                  { path: 'permissions', element: <PermissionsPage /> },
                  { path: 'audit', element: <AuditPage /> },
                  { path: 'appearance', element: <AppearancePage /> },
                ],
              },
              { path: '*', element: <NotFoundPage /> },
            ],
          },
        ],
      },
    ],
  },
]
