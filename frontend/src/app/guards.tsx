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
import type { ReactNode } from 'react'
import { Navigate, Outlet, useLocation } from 'react-router'
import { startSession } from '../api/client'
import { ErrorAlert, Loading } from '../components/Status'
import { NotFoundPage } from '../pages/StatusPages'
import { useSession, useUser } from './session'

/** ログインしていなければ、ログインの画面へ移す。 */
export function SignedIn({ children }: { children: ReactNode }) {
  const session = useSession()
  const { pathname, search } = useLocation()
  switch (session.status) {
    case 'starting':
      return <Loading />
    case 'unreachable':
      return (
        <div className="standalone">
          <ErrorAlert error={session.error} onRetry={() => void startSession()} />
        </div>
      )
    case 'anonymous': {
      const here = pathname + search
      const keep = !session.loggedOut && here !== '/'
      return <Navigate to={keep ? `/login?next=${encodeURIComponent(here)}` : '/login'} replace />
    }
    case 'signed-in':
      // 別の人でログインし直したら、前の人の画面の状態を残さない
      return (
        <div key={session.user.id} className="app-root">
          {children}
        </div>
      )
  }
}

/** 管理者の画面。守るのはサーバーの側で、ここは見せないだけ。 */
export function AdminOnly() {
  return useUser().admin ? <Outlet /> : <NotFoundPage />
}
