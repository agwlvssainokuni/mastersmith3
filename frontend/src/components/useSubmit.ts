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
import { useState } from 'react'
import { toApiError, type ApiError } from '../api/problem'

export interface Submit {
  running: boolean
  error: ApiError | undefined
  /** @returns 成功したか */
  run: (work: () => Promise<void>) => Promise<boolean>
}

/** フォームの送信。二重の送信を止め、失敗を画面に出せるようにする。 */
export function useSubmit(): Submit {
  const [running, setRunning] = useState(false)
  const [error, setError] = useState<ApiError>()
  const run = async (work: () => Promise<void>) => {
    setRunning(true)
    setError(undefined)
    try {
      await work()
      return true
    } catch (cause) {
      setError(toApiError(cause))
      return false
    } finally {
      setRunning(false)
    }
  }
  return { running, error, run }
}
