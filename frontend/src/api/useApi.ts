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
import { call, type Method } from './client'
import { toApiError, type ApiError } from './problem'

export interface ApiRequest {
  method: Method
  path: string
  body?: unknown
}

export interface Loaded<T> {
  /** 今の要求の結果。読み込み中か失敗なら undefined */
  data: T | undefined
  /** 最後に読めた結果。次の結果が届くまで前の表示を残すときに使う */
  latest: T | undefined
  error: ApiError | undefined
  loading: boolean
  reload: () => void
}

interface Result<T> {
  key: string | null
  data?: T
  error?: ApiError
}

/** 要求の内容が変わるたびに読み込む。null なら何もしない。 */
export function useApi<T>(request: ApiRequest | null): Loaded<T> {
  const [version, setVersion] = useState(0)
  const [result, setResult] = useState<Result<T>>({ key: null })
  const key = request === null ? null : JSON.stringify([version, request])

  useEffect(() => {
    if (key === null) return
    const [, { method, path, body }] = JSON.parse(key) as [number, ApiRequest]
    const controller = new AbortController()
    call<T>(method, path, body, controller.signal).then(
      (data) => {
        if (!controller.signal.aborted) setResult({ key, data })
      },
      (error: unknown) => {
        if (!controller.signal.aborted) setResult({ key, error: toApiError(error) })
      },
    )
    return () => controller.abort()
  }, [key])

  const reload = useCallback(() => setVersion((value) => value + 1), [])
  const current = result.key === key
  return {
    data: current ? result.data : undefined,
    latest: key === null ? undefined : result.data,
    error: current ? result.error : undefined,
    loading: key !== null && !current,
    reload,
  }
}
