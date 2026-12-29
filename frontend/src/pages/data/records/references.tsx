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

import type { ColumnDefinition, ReferenceOptions, TableDefinition } from '../../../api/types'
import { useApi, type Loaded } from '../../../api/useApi'

/** 参照の列を指すもの */
export type ReferenceTarget = Pick<TableDefinition, 'schema' | 'name'>

/** 一覧から選べる参照（REFERENCE）の選択肢（REC-031）。ほかの列では読まない */
export function useReferenceOptions(target: ReferenceTarget, column: ColumnDefinition): Loaded<ReferenceOptions> {
  return useApi<ReferenceOptions>(
    column.reference?.source === 'REFERENCE'
      ? {
          method: 'POST',
          path: '/api/records/references/options',
          body: { schema: target.schema, table: target.name, column: column.name },
        }
      : null,
  )
}

/** 参照の選択肢に出す文字。見出しが値と同じなら、値だけ */
export function referenceText(value: string, label: string | null): string {
  return label === null || label === '' || label === value ? value : `${value} ${label}`
}

/** 参照の値の見出し（REC-033）。無ければ何も出さない */
export function ReferenceLabel({
  target,
  column,
  value,
}: {
  target: ReferenceTarget
  column: ColumnDefinition
  value: string | null | undefined
}) {
  const found = useApi<{ label: string | null }>(
    column.reference && value !== null && value !== undefined && value !== ''
      ? {
          method: 'POST',
          path: '/api/records/references/label',
          body: { schema: target.schema, table: target.name, column: column.name, value },
        }
      : null,
  )
  const label = found.data?.label
  if (!label || label === value) return null
  return <div className="muted">{label}</div>
}
