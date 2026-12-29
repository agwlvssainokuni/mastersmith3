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
import { useCallback, useEffect, useState } from 'react'
import { Navigate } from 'react-router'
import { logout } from '../api/client'
import { toApiError, type ApiError } from '../api/problem'
import { useSession } from '../app/session'
import { ErrorAlert, Loading } from '../components/Status'

/** ログアウト。画面の移動として行うことで、未反映の変更があるときの確かめが、ほかの移動と同じように働く。 */
export function LogoutPage() {
  const session = useSession()
  const [error, setError] = useState<ApiError>()
  const run = useCallback(() => {
    logout().catch((cause: unknown) => setError(toApiError(cause)))
  }, [])
  useEffect(run, [run])
  if (session.status === 'anonymous') return <Navigate to="/login" replace />
  return (
    <div className="standalone">
      {error ? (
        <ErrorAlert
          error={error}
          onRetry={() => {
            setError(undefined)
            run()
          }}
        />
      ) : (
        <Loading />
      )}
    </div>
  )
}
