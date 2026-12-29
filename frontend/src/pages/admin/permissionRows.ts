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
import type { Effective, Label, MainLevel, PermissionSchema, PermissionTable, ScopeLevel } from '../../api/types'
import { labelText } from '../../components/labels'

export interface Scope {
  schema: string
  table: string | null
  column: string | null
}

/** 権限の木の1行 */
export interface PermissionRow {
  /** 行を見分ける値。名前に点が入っていても混ざらない */
  id: string
  scope: Scope
  level: ScopeLevel
  name: string
  /** 名前と違うときだけの、表示名 */
  label: string | null
  view: boolean
  marks: ('primaryKey' | 'foreignKey')[]
  main: MainLevel | null
  /** 列では undefined（付けられない） */
  create: boolean | null | undefined
  delete: boolean | null | undefined
  effective: Effective
  /** 作成と削除の実効の値。列には無い */
  effectiveCreate?: Effective<'ALLOW' | 'DENY'>
  effectiveDelete?: Effective<'ALLOW' | 'DENY'>
  expandable: boolean
}

export function rowId(scope: Scope): string {
  return JSON.stringify([scope.schema, scope.table, scope.column])
}

export function scopeName({ schema, table, column }: Scope): string {
  return [schema, table, column].filter((part) => part !== null).join('.')
}

/** 設定のある階層の、対象の名前 */
export function scopeAt({ schema, table, column }: Scope, level: ScopeLevel): string {
  return scopeName({ schema, table: level === 'SCHEMA' ? null : table, column: level === 'COLUMN' ? column : null })
}

export interface TreeView {
  /** テーブルの表示名か名前の一部 */
  keyword: string
  /** 閉じたスキーマ */
  closed: Set<string>
  /** 開いたテーブル */
  opened: Set<string>
  language: string
}

/** 絞り込みと開閉を当てて、見える行だけを上から並べる。 */
export function visibleRows(tree: PermissionSchema[], { keyword, closed, opened, language }: TreeView) {
  const word = keyword.trim().toLowerCase()
  const matches = ({ name, label }: PermissionTable) => `${name} ${label.ja} ${label.en}`.toLowerCase().includes(word)
  const labelOf = (label: Label, name: string) => {
    const text = labelText(label, language, name)
    return text === name ? null : text
  }
  const rows: PermissionRow[] = []
  for (const schema of tree) {
    const tables = schema.tables.filter(matches)
    if (tables.length === 0) continue
    const schemaScope: Scope = { schema: schema.name, table: null, column: null }
    rows.push({
      id: rowId(schemaScope),
      scope: schemaScope,
      level: 'SCHEMA',
      name: schema.name,
      label: labelOf(schema.label, schema.name),
      view: false,
      marks: [],
      main: schema.main,
      create: schema.create,
      delete: schema.delete,
      effective: schema.effective,
      effectiveCreate: schema.effectiveCreate,
      effectiveDelete: schema.effectiveDelete,
      expandable: true,
    })
    // スキーマは初めから開き、テーブルは初めは閉じておく
    if (closed.has(rowId(schemaScope))) continue
    for (const table of tables) {
      const tableScope: Scope = { schema: schema.name, table: table.name, column: null }
      rows.push({
        id: rowId(tableScope),
        scope: tableScope,
        level: 'TABLE',
        name: table.name,
        label: labelOf(table.label, table.name),
        view: table.view,
        marks: [],
        main: table.main,
        create: table.create,
        delete: table.delete,
        effective: table.effective,
        effectiveCreate: table.effectiveCreate,
        effectiveDelete: table.effectiveDelete,
        expandable: true,
      })
      if (!opened.has(rowId(tableScope))) continue
      for (const column of table.columns) {
        const scope: Scope = { schema: schema.name, table: table.name, column: column.name }
        rows.push({
          id: rowId(scope),
          scope,
          level: 'COLUMN',
          name: column.name,
          label: labelOf(column.label, column.name),
          view: false,
          marks: [
            ...(column.primaryKey ? (['primaryKey'] as const) : []),
            ...(column.foreignKey ? (['foreignKey'] as const) : []),
          ],
          main: column.main,
          create: undefined,
          delete: undefined,
          effective: column.effective,
          expandable: false,
        })
      }
    }
  }
  return rows
}
