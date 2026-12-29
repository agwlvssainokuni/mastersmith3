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

import { Button } from 'make-you-chic-ui'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import type { ColumnDefinition, Denial, Row, RowValues, TableDefinition } from '../../../api/types'
import { DataGrid, type DataGridColumn, type DataGridSort, type RowState } from '../../../components/DataGrid'
import { isNumeric } from '../../../components/value'
import { isBaseRow, rowId, type BaseRow, type EditAction, type Edits } from './edits'
import { FieldEditor } from './FieldEditor'
import { listColumns, useRecordTexts } from './useRecordTable'
import { ValueText } from './ValueText'

/** 表に並べる1行。追加する行には base が無い */
interface GridRow {
  id: string
  row: Row | undefined
  base: BaseRow | undefined
  /** 変えた分だけの値。追加する行では、入れた値 */
  changes: RowValues
}

export interface RecordGridProps {
  definition: TableDefinition
  rows: Row[]
  edits: Edits
  sort: DataGridSort | null
  /** 変えられる列が1つでもあるか */
  editable: boolean
  onSort: (key: string) => void
  onEdit: (action: EditAction) => void
  onDetail: (id: string) => void
  onPick: (pick: { id: string; base: BaseRow | undefined; column: string }) => void
  /** 参照先から選んだ値の、見出し */
  pickedLabel: (column: string, value: string | null | undefined) => string | undefined
  emptyMessage: string
}

/** 表に出す、追加する行の数。CSV から大量に読み込んでも、表が重くならないようにする */
export const SHOWN_ADDED = 100

/** 行の一覧の表。追加する行を先頭に出し、変えた分を重ねて見せる（REC-002・REC-020）。 */
export function RecordGrid(props: RecordGridProps) {
  const { t } = useTranslation()
  const { definition, edits, onEdit } = props
  const { timeZone, nameOf, problemOf } = useRecordTexts(definition)
  const [editing, setEditing] = useState<{ rowId: string; columnKey: string } | null>(null)
  const columnOf = (name: string) => definition.columns.find((column) => column.name === name)

  const rows: GridRow[] = [
    ...edits.added
      .slice(0, SHOWN_ADDED)
      .map(({ id, values }) => ({ id, row: undefined, base: undefined, changes: values })),
    ...props.rows.map((row, index): GridRow => {
      if (!isBaseRow(row)) return { id: `#${index}`, row, base: undefined, changes: {} }
      const id = rowId(row.key)
      return { id, row, base: edits.updated.get(id)?.base ?? row, changes: edits.updated.get(id)?.values ?? {} }
    }),
  ]
  const valueOf = (row: GridRow, name: string) =>
    row.changes[name] === undefined ? row.row?.values[name] : row.changes[name]

  const stateOf = (row: GridRow): RowState | undefined => {
    if (edits.problems.has(row.id)) return 'error'
    if (row.row === undefined) return 'added'
    if (edits.deleted.has(row.id)) return 'deleted'
    return edits.updated.has(row.id) ? 'changed' : undefined
  }
  const isEditable = (row: GridRow, name: string) => {
    const column = columnOf(name)
    if (!column || edits.deleted.has(row.id)) return false
    return row.row === undefined ? column.create === null : row.base !== undefined && column.update === null
  }
  const start = (row: GridRow, name: string) => {
    const column = columnOf(name)
    if (!column) return
    const value = valueOf(row, name)
    // 長い文字と、途中で切れた値は、全文の見える詳細で直す
    if (column.formPart === 'textarea' || row.row?.truncated.includes(name)) props.onDetail(row.id)
    else if (column.valueType === 'BOOLEAN' && !column.nullable && column.options.length === 0) {
      onEdit({ type: 'set', id: row.id, base: row.base, column: name, value: value === 'true' ? 'false' : 'true' })
    } else setEditing({ rowId: row.id, columnKey: name })
  }

  const columns = listColumns(definition).map((column): DataGridColumn<GridRow> => {
    const name = nameOf(column)
    return {
      key: column.name,
      header: name,
      subHeader: name === column.name ? undefined : column.name,
      primaryKey: column.primaryKey,
      align: isNumeric(column.valueType) && column.options.length === 0 ? 'end' : 'start',
      width: column.list.width ?? undefined,
      // 比べ方が「空・空でない」だけの列は、並べ替えもできない
      sortable: column.list.sortable && column.operators.includes('EQ'),
      // どの列も変えられないテーブルでは、1つずつには印を付けない
      lockedReason: lockedReason(column, props.editable, (denial) => t(`records.denials.${denial}`)),
      render: (row) => {
        const value = valueOf(row, column.name)
        const changed = row.changes[column.name] !== undefined
        const label = changed ? props.pickedLabel(column.name, value) : undefined
        return (
          <>
            <ValueText
              formatted
              column={column}
              value={value}
              timeZone={timeZone}
              truncated={!changed && row.row?.truncated.includes(column.name)}
            />
            {label && <span className="muted"> {label}</span>}
          </>
        )
      },
    }
  })
  const editsPossible = props.editable || definition.create === null || definition.delete === null

  return (
    <DataGrid
      fill
      aria-label={t('records.list', { name: nameOf(definition) })}
      columns={columns}
      rows={rows}
      rowId={(row) => row.id}
      rowState={editsPossible ? stateOf : undefined}
      rowStateLabel={(state) => t(`records.states.${state}`)}
      cellState={(row, name) => {
        const problem = edits.problems.get(row.id)?.find((entry) => entry.column === name)
        if (problem) return { state: 'error', message: problemOf(problem) }
        return row.row !== undefined && row.changes[name] !== undefined ? { state: 'changed' } : undefined
      }}
      isEditable={isEditable}
      editing={editing}
      onEdit={start}
      renderEditor={(row, name) => {
        const column = columnOf(name)
        return (
          column && (
            <FieldEditor
              inline
              target={definition}
              column={column}
              value={valueOf(row, name)}
              timeZone={timeZone}
              label={nameOf(column)}
              onCommit={(value) => {
                onEdit({ type: 'set', id: row.id, base: row.base, column: name, value })
                setEditing(null)
              }}
              onCancel={() => setEditing(null)}
              onPick={() => {
                setEditing(null)
                props.onPick({ id: row.id, base: row.base, column: name })
              }}
            />
          )
        )
      }}
      renderActions={(row) =>
        row.row !== undefined && row.base === undefined ? null : (
          <div className="records-row-actions">
            <Button size="sm" variant="ghost" onClick={() => props.onDetail(row.id)}>
              {t('common.detail')}
            </Button>
            {stateOf(row) ? (
              <Button size="sm" variant="ghost" onClick={() => onEdit({ type: 'revert', id: row.id })}>
                {t('records.revert')}
              </Button>
            ) : (
              <Button
                size="sm"
                variant="ghost"
                disabled={definition.delete !== null}
                title={definition.delete === null ? undefined : t(`records.denials.${definition.delete}`)}
                onClick={() => row.base && onEdit({ type: 'delete', base: row.base })}
              >
                {t('records.delete')}
              </Button>
            )}
          </div>
        )
      }
      sort={props.sort}
      onSort={props.onSort}
      emptyMessage={props.emptyMessage}
    />
  )
}

function lockedReason(
  { update }: ColumnDefinition,
  editable: boolean,
  text: (denial: Denial) => string,
): string | undefined {
  return editable && update !== null && update !== 'PRIMARY_KEY' ? text(update) : undefined
}
