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
import type { DslError, Row } from './types'

/** 項目の誤り（COM-003） */
export interface FieldError {
  field: string
  reason: string
}

/** ファイルの中の誤り（ROL-041・REC-041） */
export interface LocatedError {
  location: string
  line: number | null
  reason: string
}

/** 行の誤り（REC-022・REC-023） */
export interface RowError {
  /** 送った変更の番号。どの行か分からなければ null */
  index: number | null
  column: string | null
  reason: string
  /** ほかの人が変えていたときの、今の行 */
  current: Row | null
}

/** エラー応答（COM-002） */
export interface Problem {
  title: string
  detail: string
  status: number
  code: string
  reason?: string
  traceId?: string
  fieldErrors?: FieldError[]
  /** ファイルの中の誤り。DSL の誤り（DSL_INVALID）は dslErrors で読む */
  errors?: LocatedError[]
  /** errors が多すぎて途中までのときの、全部の件数 */
  errorCount?: number
  /** 上限を超えたときの、件数と上限 */
  count?: number
  max?: number
  rowErrors?: RowError[]
}

/** 応答が届かなかったときの code。文言は画面が持つ */
export const NETWORK = 'NETWORK'

export class ApiError extends Error {
  readonly problem: Problem

  constructor(problem: Problem, options?: ErrorOptions) {
    super(problem.code, options)
    this.name = 'ApiError'
    this.problem = problem
  }

  /** 項目の誤りの理由。無ければ undefined */
  reasonOf(field: string): string | undefined {
    return this.problem.fieldErrors?.find((error) => error.field === field)?.reason
  }

  /** DSL の誤り（DSL-010）。ほかのエラーなら undefined */
  get dslErrors(): DslError[] | undefined {
    return this.problem.code === 'DSL_INVALID' ? (this.problem.errors as unknown as DslError[]) : undefined
  }

  static network(cause: unknown): ApiError {
    return new ApiError({ title: '', detail: '', status: 0, code: NETWORK }, { cause })
  }

  static async from(response: Response): Promise<ApiError> {
    try {
      return new ApiError((await response.json()) as Problem)
    } catch (cause) {
      // 途中のプロキシなどが返した、アプリの形でない応答
      return new ApiError({ title: '', detail: '', status: response.status, code: NETWORK }, { cause })
    }
  }
}

export function toApiError(error: unknown): ApiError {
  return error instanceof ApiError ? error : ApiError.network(error)
}
