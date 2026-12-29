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
import { useSyncExternalStore } from 'react'
import { getSession, subscribeSession, type SessionState, type User } from '../api/client'

export function useSession(): SessionState {
  return useSyncExternalStore(subscribeSession, getSession)
}

/** ログインしている人。ログインの後の画面だけで使う。 */
export function useUser(): User {
  const session = useSession()
  if (session.status !== 'signed-in') throw new Error('ログインの後の画面だけで使う')
  return session.user
}

/** ログインの後に戻る先。自分のサイトの中の道だけを認める（AUT-013）。 */
export function safeNext(next: string | null): string {
  return next !== null && /^\/(?![/\\])/.test(next) && !next.startsWith('/login') ? next : '/'
}
