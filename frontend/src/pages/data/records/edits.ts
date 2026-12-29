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
import type { RowError } from '../../../api/problem'
import type { ColumnDefinition, Row, RowValues } from '../../../api/types'

/** 主キーで指せる行。変更と削除は、この形の行にだけ行える */
export interface BaseRow extends Row {
  key: Record<string, string>
  rowVersion: string
}

export interface CellProblem {
  /** 行の全体の問題なら null */
  column: string | null
  reason: string
}

/** 未反映の変更（REC-020）。ページや絞り込みを変えても残る。 */
export interface Edits {
  /** 追加する行。書いていない列は、値を入れていない（DB の既定値になる） */
  added: { id: string; values: RowValues }[]
  /** 変える行。values は変えた列だけ */
  updated: Map<string, { base: BaseRow; values: RowValues }>
  deleted: Map<string, BaseRow>
  /** 反映しようとして見つかった誤り。行の ID ごと */
  problems: Map<string, CellProblem[]>
  /** ほかの人が先に変えていた行の、今の値 */
  conflicts: Map<string, BaseRow>
}

export const NO_EDITS: Edits = {
  added: [],
  updated: new Map(),
  deleted: new Map(),
  problems: new Map(),
  conflicts: new Map(),
}

export type EditAction =
  | { type: 'add'; id: string; values: RowValues }
  | { type: 'set'; id: string; base?: BaseRow; column: string; value: string | null }
  | { type: 'unset'; id: string; column: string }
  | { type: 'delete'; base: BaseRow }
  | { type: 'revert'; id: string }
  | { type: 'reject'; ids: string[]; errors: RowError[] }
  /** CSV を調べた結果を、未反映の変更として加える */
  | { type: 'import'; added: { id: string; values: RowValues }[]; changed: { base: BaseRow; values: RowValues }[] }
  | { type: 'rebase'; id: string }
  /** どうするかを決めずに窓を閉じた。変更は残り、次に反映するときにまた確かめる */
  | { type: 'postpone' }
  | { type: 'clear' }

export function rowId(key: Record<string, string>): string {
  return JSON.stringify(Object.entries(key).toSorted(([a], [b]) => (a < b ? -1 : 1)))
}

export function isBaseRow(row: Row): row is BaseRow {
  return row.key !== null && row.rowVersion !== null
}

/** 追加する行に、始めから入れておく値。必ず入れる真偽は、触らなくても「いいえ」で送れるようにする（REC-021） */
export function initialValues(columns: ColumnDefinition[]): RowValues {
  return Object.fromEntries(
    columns
      .filter(
        ({ valueType, required, create, options }) =>
          valueType === 'BOOLEAN' && required && create === null && options.length === 0,
      )
      .map(({ name }) => [name, 'false']),
  )
}

export function countOf(edits: Edits): number {
  return edits.added.length + edits.updated.size + edits.deleted.size
}

function without<V>(map: Map<string, V>, id: string): Map<string, V> {
  if (!map.has(id)) return map
  const next = new Map(map)
  next.delete(id)
  return next
}

function withoutProblem(edits: Edits, id: string, column: string): Map<string, CellProblem[]> {
  const left = edits.problems.get(id)?.filter((problem) => problem.column !== null && problem.column !== column) ?? []
  return left.length === 0 ? without(edits.problems, id) : new Map(edits.problems).set(id, left)
}

export function reduceEdits(edits: Edits, action: EditAction): Edits {
  switch (action.type) {
    case 'add':
      return { ...edits, added: [{ id: action.id, values: action.values }, ...edits.added] }
    case 'set': {
      const { id, column, value } = action
      const problems = withoutProblem(edits, id, column)
      if (edits.added.some((row) => row.id === id)) {
        return {
          ...edits,
          problems,
          added: edits.added.map((row) =>
            row.id === id ? { ...row, values: { ...row.values, [column]: value } } : row,
          ),
        }
      }
      const base = edits.updated.get(id)?.base ?? action.base
      if (base === undefined) return edits
      const values = { ...edits.updated.get(id)?.values, [column]: value }
      // 元の値に戻したら、変更から外す。途中で切れた値とは比べられない
      if (!base.truncated.includes(column) && base.values[column] === value) delete values[column]
      return Object.keys(values).length === 0
        ? { ...edits, problems: without(edits.problems, id), updated: without(edits.updated, id) }
        : { ...edits, problems, updated: new Map(edits.updated).set(id, { base, values }) }
    }
    case 'unset':
      return {
        ...edits,
        problems: withoutProblem(edits, action.id, action.column),
        added: edits.added.map((row) => {
          if (row.id !== action.id) return row
          const values = { ...row.values }
          delete values[action.column]
          return { ...row, values }
        }),
      }
    case 'import':
      return {
        ...edits,
        added: [...action.added, ...edits.added],
        updated: new Map([
          ...edits.updated,
          ...action.changed.map((change) => [rowId(change.base.key), change] as const),
        ]),
      }
    case 'delete': {
      const id = rowId(action.base.key)
      return {
        ...edits,
        updated: without(edits.updated, id),
        problems: without(edits.problems, id),
        deleted: new Map(edits.deleted).set(id, action.base),
      }
    }
    case 'revert':
      return {
        added: edits.added.filter((row) => row.id !== action.id),
        updated: without(edits.updated, action.id),
        deleted: without(edits.deleted, action.id),
        problems: without(edits.problems, action.id),
        conflicts: without(edits.conflicts, action.id),
      }
    case 'reject': {
      // 1行だけを保存しようとしたときは、ほかの行の誤りを残す
      const problems = new Map([...edits.problems].filter(([id]) => !action.ids.includes(id)))
      const conflicts = new Map<string, BaseRow>()
      for (const { index, column, reason, current } of action.errors) {
        const id = index === null ? undefined : action.ids[index]
        if (id === undefined) continue
        problems.set(id, [...(problems.get(id) ?? []), { column, reason }])
        if (current && isBaseRow(current)) conflicts.set(id, current)
      }
      return { ...edits, problems, conflicts }
    }
    case 'rebase': {
      // 今の値の上に、自分の変更を重ねる
      const base = edits.conflicts.get(action.id)
      const conflicts = without(edits.conflicts, action.id)
      const problems = without(edits.problems, action.id)
      if (base === undefined) return edits
      if (edits.deleted.has(action.id)) {
        return { ...edits, conflicts, problems, deleted: new Map(edits.deleted).set(action.id, base) }
      }
      const mine = edits.updated.get(action.id)
      if (mine === undefined) return { ...edits, conflicts, problems }
      const values = Object.fromEntries(
        Object.entries(mine.values).filter(([name, value]) => base.values[name] !== value),
      )
      return {
        ...edits,
        conflicts,
        problems,
        updated:
          Object.keys(values).length === 0
            ? without(edits.updated, action.id)
            : new Map(edits.updated).set(action.id, { base, values }),
      }
    }
    case 'postpone':
      return { ...edits, conflicts: new Map() }
    case 'clear':
      return NO_EDITS
  }
}

export interface Change {
  operation: 'CREATE' | 'UPDATE' | 'DELETE'
  key?: Record<string, string>
  rowVersion?: string
  values: RowValues
}

/**
 * 反映の要求にする。
 *
 * @param only 1行だけを保存するときの、行の ID
 * @returns ids は、変更の番号から行の ID を引くためのもの
 */
export function toChanges(edits: Edits, only?: string): { ids: string[]; changes: Change[] } {
  const entries: [string, Change][] = [
    ...[...edits.deleted].map(([id, { key, rowVersion }]): [string, Change] => [
      id,
      { operation: 'DELETE', key, rowVersion, values: {} },
    ]),
    ...[...edits.updated].map(([id, { base, values }]): [string, Change] => [
      id,
      { operation: 'UPDATE', key: base.key, rowVersion: base.rowVersion, values },
    ]),
    ...edits.added.map(({ id, values }): [string, Change] => [id, { operation: 'CREATE', values }]),
  ]
  const chosen = only === undefined ? entries : entries.filter(([id]) => id === only)
  return { ids: chosen.map(([id]) => id), changes: chosen.map(([, change]) => change) }
}
