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

import './DataGrid.css'
import { Icon, Tooltip } from 'make-you-chic-ui'
import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'

export type RowState = 'added' | 'changed' | 'deleted' | 'error'
export type CellState = 'changed' | 'error'

export interface DataGridColumn<T> {
  key: string
  header: string
  /** 見出しの下に小さく出す説明（DB の列の名前など） */
  subHeader?: string
  primaryKey?: boolean
  align?: 'start' | 'end'
  width?: number
  sortable?: boolean
  /** 編集できない理由。見出しに「読取」の印を付けて示す */
  lockedReason?: string
  render: (row: T) => ReactNode
}

export interface DataGridSort {
  key: string
  direction: 'asc' | 'desc'
}

export interface DataGridProps<T> {
  columns: DataGridColumn<T>[]
  rows: T[]
  rowId: (row: T) => string
  rowState?: (row: T) => RowState | undefined
  /** 行の先頭の印に付ける説明 */
  rowStateLabel?: (state: RowState) => string
  cellState?: (row: T, columnKey: string) => { state: CellState; message?: string } | undefined
  isEditable?: (row: T, columnKey: string) => boolean
  editing?: { rowId: string; columnKey: string } | null
  onEdit?: (row: T, columnKey: string) => void
  renderEditor?: (row: T, columnKey: string) => ReactNode
  renderActions?: (row: T) => ReactNode
  sort?: DataGridSort | null
  onSort?: (key: string) => void
  emptyMessage: string
  /** 親の残りの高さを使い、表の中でスクロールさせる */
  fill?: boolean
  'aria-label': string
}

const MARK: Record<RowState, string> = { added: '＋', changed: '●', deleted: '×', error: '!' }
const MARK_WIDTH = 36

export function DataGrid<T>(props: DataGridProps<T>) {
  const { t } = useTranslation()
  const { columns, rows, sort } = props
  const showMark = props.rowState !== undefined
  let left = showMark ? MARK_WIDTH : 0
  const stickyLeft = new Map<string, number>()
  for (const column of columns) {
    if (column.primaryKey) {
      stickyLeft.set(column.key, left)
      left += column.width ?? 120
    }
  }
  const lastSticky = [...stickyLeft.keys()].at(-1)

  const stickyProps = (column: DataGridColumn<T>) => {
    const offset = stickyLeft.get(column.key)
    if (offset === undefined) {
      return { className: '', style: column.width ? { width: column.width, minWidth: column.width } : undefined }
    }
    const width = column.width ?? 120
    return {
      className: `data-grid-sticky-start${column.key === lastSticky ? ' data-grid-sticky-last' : ''}`,
      style: { left: offset, width, minWidth: width },
    }
  }

  return (
    <div className={`data-grid-wrapper${props.fill ? ' data-grid-wrapper--fill' : ''}`}>
      <table className="data-grid" aria-label={props['aria-label']}>
        <thead>
          <tr>
            {showMark && <th className="data-grid-mark data-grid-sticky-start" aria-label={t('grid.state')} />}
            {columns.map((column) => {
              const sticky = stickyProps(column)
              const active = sort?.key === column.key ? sort.direction : undefined
              return (
                <th
                  key={column.key}
                  className={`${sticky.className}${column.align === 'end' ? ' data-grid-align-end' : ''}`}
                  style={sticky.style}
                  aria-sort={active === 'asc' ? 'ascending' : active === 'desc' ? 'descending' : undefined}
                >
                  <button
                    type="button"
                    className="data-grid-header-button"
                    disabled={!column.sortable}
                    onClick={() => props.onSort?.(column.key)}
                  >
                    {column.header}
                    {column.subHeader && <span className="data-grid-header-sub">{column.subHeader}</span>}
                    {active && <Icon name={active === 'asc' ? 'chevron-up' : 'chevron-down'} size={14} />}
                  </button>
                  {column.lockedReason && (
                    <Tooltip content={column.lockedReason}>
                      {/* 理由をキーボードだけでも読めるようにする */}
                      {/* oxlint-disable-next-line jsx-a11y/no-noninteractive-tabindex */}
                      <span tabIndex={0} className="data-grid-header-lock">
                        {t('grid.readOnly')}
                      </span>
                    </Tooltip>
                  )}
                </th>
              )
            })}
            {props.renderActions && <th className="data-grid-sticky-end">{t('grid.actions')}</th>}
          </tr>
        </thead>
        <tbody>
          {rows.length === 0 && (
            <tr>
              <td className="data-grid-empty" colSpan={columns.length + 2}>
                {props.emptyMessage}
              </td>
            </tr>
          )}
          {rows.map((row) => {
            const id = props.rowId(row)
            const state = props.rowState?.(row)
            return (
              <tr key={id} className={`data-grid-row${state ? ` data-grid-row--${state}` : ''}`}>
                {showMark && (
                  <td className="data-grid-mark data-grid-sticky-start">
                    {state && (
                      <span className={`data-grid-mark-${state}`} role="img" aria-label={props.rowStateLabel?.(state)}>
                        {MARK[state]}
                      </span>
                    )}
                  </td>
                )}
                {columns.map((column) => {
                  const sticky = stickyProps(column)
                  const cell = props.cellState?.(row, column.key)
                  const editing = props.editing?.rowId === id && props.editing.columnKey === column.key
                  const editable = props.isEditable?.(row, column.key) ?? false
                  const className = [
                    sticky.className,
                    column.align === 'end' ? 'data-grid-align-end' : '',
                    cell ? `data-grid-cell--${cell.state}` : '',
                    editing ? 'data-grid-cell--editing' : editable ? 'data-grid-cell--editable' : '',
                  ]
                    .filter(Boolean)
                    .join(' ')
                  const value = <span className="data-grid-value">{column.render(row)}</span>
                  return (
                    <td key={column.key} className={className} style={sticky.style} title={cell?.message}>
                      {editing ? (
                        props.renderEditor?.(row, column.key)
                      ) : editable ? (
                        <button
                          type="button"
                          className="data-grid-cell-button"
                          onClick={() => props.onEdit?.(row, column.key)}
                        >
                          {value}
                          {/* 値も読み上げられるよう、ボタンの名前は中身のままにして、操作だけを添える */}
                          <span className="visually-hidden">{t('grid.editCell', { name: column.header })}</span>
                        </button>
                      ) : (
                        value
                      )}
                      {cell?.message && <span className="visually-hidden">{cell.message}</span>}
                    </td>
                  )
                })}
                {props.renderActions && <td className="data-grid-sticky-end">{props.renderActions(row)}</td>}
              </tr>
            )
          })}
        </tbody>
      </table>
    </div>
  )
}
