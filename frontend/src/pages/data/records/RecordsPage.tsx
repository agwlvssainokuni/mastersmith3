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
import './RecordsPage.css'
import { Alert, Button, useToast } from 'make-you-chic-ui'
import { useEffect, useReducer, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Navigate, useLocation, useParams, useSearchParams } from 'react-router'
import { call } from '../../../api/client'
import { NETWORK, toApiError, type ApiError } from '../../../api/problem'
import type { CsvImported, Row, RowPage, TableDefinition } from '../../../api/types'
import { useApi } from '../../../api/useApi'
import { useWorkspace } from '../../../app/workspace'
import { ConfirmDialog } from '../../../components/ConfirmDialog'
import { CsvExport } from '../../../components/CsvExport'
import type { DataGridSort } from '../../../components/DataGrid'
import { LeaveGuard } from '../../../components/LeaveGuard'
import { Page } from '../../../components/Page'
import { Pager } from '../../../components/Pager'
import { ErrorAlert, Loadable, Loading } from '../../../components/Status'
import { zoneNote } from '../../../components/useDateTime'
import { ChangeList } from './ChangeList'
import { ConflictDialog } from './ConflictDialog'
import { CsvImport } from './CsvImport'
import { countOf, initialValues, isBaseRow, NO_EDITS, reduceEdits, rowId, toChanges, type BaseRow } from './edits'
import { nextSort, readFilter, writeFilter, type Filter } from './filter'
import { FilterPanel } from './FilterPanel'
import { RecordGrid, SHOWN_ADDED } from './RecordGrid'
import { ReferencePicker } from './ReferencePicker'
import { RowDetail } from './RowDetail'
import { currentValues, useRecordTexts } from './useRecordTable'

const SIZES = [20, 50, 100, 200]
const DEFAULT_SIZE = 50

/** 行の一覧と編集（REC・UI-040）。絞り込み・並び・ページは URL に含める。 */
export function RecordsPage() {
  const { schema = '', table = '' } = useParams()
  // テーブルが変わったら作り直す。未反映の変更が、ほかのテーブルに持ち越されることはない
  return <TableLoader key={JSON.stringify([schema, table])} schema={schema} table={table} />
}

interface TableProps {
  schema: string
  table: string
}

function TableLoader({ schema, table }: TableProps) {
  const { key } = useLocation()
  const { switchedAt, reload: reloadMenu } = useWorkspace()
  const definition = useApi<TableDefinition>({
    method: 'POST',
    path: '/api/records/definition',
    body: { schema, table },
  })
  const loaded = definition.latest
  if (loaded) {
    // DSL が変わっていれば、メニューも変わっていることがある
    const reload = () => {
      definition.reload()
      reloadMenu()
    }
    return <Records definition={loaded} onReloadDefinition={reload} />
  }
  // 作業ロールを切り替えて見えなくなったテーブルでは、ホームへ移る（UI-002）
  if (definition.error?.problem.status === 404 && switchedAt === key) return <Navigate to="/" replace />
  return (
    <Page title={table}>
      <Loadable state={definition}>{() => null}</Loadable>
    </Page>
  )
}

function positive(text: string | null, fallback: number): number {
  const value = Number(text)
  return Number.isInteger(value) && value >= 1 ? value : fallback
}

type Dialog = 'apply' | 'discard' | 'list' | 'export' | 'import' | { detail: string }

/** 参照先から選んでいる途中のセル */
interface Picking {
  id: string
  base: BaseRow | undefined
  column: string
}

function Records(props: { definition: TableDefinition; onReloadDefinition: () => void }) {
  const { t } = useTranslation()
  const toast = useToast()
  const { pathname } = useLocation()
  const { definition } = props
  const { schema, name: table, columns } = definition
  const texts = useRecordTexts(definition)
  const [params, setParams] = useSearchParams()
  const [edits, dispatch] = useReducer(reduceEdits, NO_EDITS)
  const [dialog, setDialog] = useState<Dialog | null>(null)
  const [applyError, setApplyError] = useState<ApiError>()
  /** 前の反映が届いたか分からないままか。追加をもう一度送ると、二重になることがある */
  const [uncertain, setUncertain] = useState(false)
  /** 反映を断られた回数。変わるたびに、誤りのセルへ移る */
  const [rejections, setRejections] = useState(0)
  const [picking, setPicking] = useState<Picking | null>(null)
  /** 参照先から選んだ値の見出し。選んだ直後に、どれを選んだか分かるようにする */
  const [labels, setLabels] = useState(new Map<string, string>())
  const newId = useRef(0)
  const count = countOf(edits)
  const { problems } = edits

  const name = texts.nameOf(definition)
  const filter = readFilter(params, columns)
  const [first] = definition.defaultSort
  const initialSort: DataGridSort | null = first
    ? { key: first.column, direction: first.descending ? 'desc' : 'asc' }
    : null
  const page = positive(params.get('page'), 1)
  const wanted = positive(params.get('size'), DEFAULT_SIZE)
  const size = SIZES.includes(wanted) ? wanted : DEFAULT_SIZE
  const query = {
    schema,
    table,
    conditions: filter.conditions,
    sort: filter.sort ? [{ column: filter.sort.key, descending: filter.sort.direction === 'desc' }] : [],
  }
  const rows = useApi<RowPage>({ method: 'POST', path: '/api/records/search', body: { ...query, page, size } })
  const items = rows.latest?.items ?? []
  // 絞り込みの誤りは、入力欄のそばに出す。表には前の結果を残さない
  const filterError = rows.error?.problem.code === 'VALIDATION_FAILED' ? rows.error : undefined
  const outdated = rows.data !== undefined && rows.data.definitionVersion !== definition.version

  const applyFilter = (next: Filter) => setParams((previous) => writeFilter(previous, next, columns))
  const onSort = (key: string) => applyFilter({ ...filter, sort: nextSort(filter.sort, initialSort, key) })
  const showPage = (nextPage: number, nextSize: number) =>
    setParams((previous) => {
      const next = new URLSearchParams(previous)
      if (nextPage === 1) next.delete('page')
      else next.set('page', String(nextPage))
      if (nextSize === DEFAULT_SIZE) next.delete('size')
      else next.set('size', String(nextSize))
      return next
    })

  /** @param only 1行だけを保存するときの、行の ID（REC-021） */
  const apply = async (only?: string) => {
    const { ids, changes } = toChanges(edits, only)
    setApplyError(undefined)
    if (changes.length === 0) {
      setDialog(null)
      return
    }
    try {
      const done = await call<{ created: number; updated: number; deleted: number }>('POST', '/api/records/apply', {
        schema,
        table,
        definitionVersion: definition.version,
        changes,
      })
      dispatch(only === undefined ? { type: 'clear' } : { type: 'revert', id: only })
      if (only === undefined || count === 1) setUncertain(false)
      toast.show({
        message: only === undefined ? t('records.applied', done) : t('records.rowSaved'),
        variant: 'success',
      })
      rows.reload()
      setDialog(null)
    } catch (cause) {
      const error = toApiError(cause)
      const errors = error.problem.rowErrors ?? []
      dispatch({ type: 'reject', ids, errors })
      setApplyError(error)
      if (isUncertain(error)) {
        setUncertain(true)
        rows.reload()
      }
      // 1行だけのときは、誤りをその窓に出す。どの列にも出せないものは、窓を閉じて知らせる
      if (only !== undefined && errors.some(({ reason }) => reason !== 'ROW_CHANGED')) return
      setRejections((value) => value + 1)
      setDialog(null)
    }
  }
  /** 詳細の窓を閉じる。何も入れなかった新しい行は、残さない */
  const closeDetail = (id: string) => {
    const added = edits.added.find((row) => row.id === id)
    const initial = initialValues(columns)
    if (added && Object.entries(added.values).every(([column, value]) => initial[column] === value)) {
      dispatch({ type: 'revert', id })
    }
    setDialog(null)
  }
  const add = () => {
    const id = `new-${++newId.current}`
    dispatch({ type: 'add', id, values: initialValues(columns) })
    setDialog({ detail: id })
  }

  const imported = (result: CsvImported) => {
    dispatch({
      type: 'import',
      added: result.added.map((values) => ({ id: `new-${++newId.current}`, values })),
      changed: result.changed.flatMap(({ row, values }) => (isBaseRow(row) ? [{ base: row, values }] : [])),
    })
    setApplyError(undefined)
    toast.show({
      message: t('records.imported', {
        added: result.added.length,
        changed: result.changed.length,
        unchanged: result.unchanged,
      }),
      variant: 'success',
    })
    // 変わった行は、見えていないページにあることが多い
    setDialog('list')
  }

  const pickedLabel = (column: string, value: string | null | undefined) =>
    value === null || value === undefined ? undefined : labels.get(JSON.stringify([column, value]))
  const pickingColumn = columns.find((column) => column.name === picking?.column)
  const picked = (value: string, label: string | null) => {
    if (!picking) return
    const { id, base, column } = picking
    dispatch({ type: 'set', id, base, column, value })
    if (label) setLabels(new Map(labels).set(JSON.stringify([column, value]), label))
    setPicking(null)
  }

  // 反映できなかったら、最初の誤りのセルへ移る。見えているページに無ければ、変更の一覧で確かめてもらう
  useEffect(() => {
    if (rejections === 0) return
    const cell = document.querySelector<HTMLElement>('.data-grid-cell--error button')
    cell?.scrollIntoView({ block: 'center', inline: 'center' })
    cell?.focus()
  }, [rejections])

  const detailId = typeof dialog === 'object' && dialog !== null ? dialog.detail : undefined
  const detailRow: Row | undefined =
    detailId === undefined
      ? undefined
      : (edits.updated.get(detailId)?.base ??
        edits.deleted.get(detailId) ??
        items.find((row) => row.key && rowId(row.key) === detailId))
  const editable = columns.some((column) => column.update === null)
  const notes = [
    definition.create && t('records.cannotCreate', { reason: t(`records.denials.${definition.create}`) }),
    definition.update && t('records.cannotUpdate', { reason: t(`records.denials.${definition.update}`) }),
    definition.delete && t('records.cannotDelete', { reason: t(`records.denials.${definition.delete}`) }),
    columns.some(({ shown, valueType }) => shown && valueType === 'DATETIME_TZ') && zoneNote(texts.timeZone, t),
  ].filter(Boolean)
  const importable = definition.open === null && !definition.view && (editable || definition.create === null)

  return (
    <Page
      title={name}
      fill
      note={
        <span className="mono muted">
          {schema}.{table}
        </span>
      }
      actions={
        <>
          <Button
            size="sm"
            variant="secondary"
            disabled={rows.latest === undefined || filterError !== undefined}
            onClick={() => setDialog('export')}
          >
            {t('records.export')}
          </Button>
          {importable && (
            <Button size="sm" variant="secondary" onClick={() => setDialog('import')}>
              {t('records.import')}
            </Button>
          )}
          <Button
            size="sm"
            disabled={definition.create !== null}
            title={definition.create === null ? undefined : t(`records.denials.${definition.create}`)}
            onClick={add}
          >
            {t('records.add')}
          </Button>
        </>
      }
    >
      <LeaveGuard active={count > 0} stays={(url) => url.pathname === pathname} />
      <FilterPanel
        // 戻るボタンなどで絞り込みが変わったら、入力欄もそろえる
        key={JSON.stringify(filter.conditions)}
        definition={definition}
        filter={filter}
        error={filterError}
        onApply={applyFilter}
      />
      {notes.length > 0 && <p className="muted">{notes.join(' ')}</p>}
      {edits.added.length > SHOWN_ADDED && (
        <p className="muted">{t('records.addedShown', { n: SHOWN_ADDED, total: edits.added.length })}</p>
      )}
      {outdated && (
        <Alert
          variant="warning"
          title={t('records.outdatedTitle')}
          action={{ label: t('records.reloadDefinition'), onClick: props.onReloadDefinition }}
        >
          {t('records.outdatedText')}
        </Alert>
      )}
      {applyError && <ApplyError error={applyError} count={problems.size} onReload={props.onReloadDefinition} />}
      {rows.error && !filterError ? (
        <ErrorAlert error={rows.error} onRetry={rows.reload} />
      ) : filterError ? (
        <Alert variant="danger" title={t('filter.errorTitle')}>
          {filterError.problem.detail}
        </Alert>
      ) : rows.latest === undefined ? (
        <Loading />
      ) : (
        <>
          <RecordGrid
            definition={definition}
            rows={items}
            edits={edits}
            sort={filter.sort ?? initialSort}
            editable={editable}
            onSort={onSort}
            onEdit={dispatch}
            onDetail={(id) => setDialog({ detail: id })}
            onPick={setPicking}
            pickedLabel={pickedLabel}
            emptyMessage={filter.conditions.length > 0 ? t('records.noMatch') : t('records.empty')}
          />
          <Pager page={page} size={size} total={rows.latest.total} sizes={SIZES} onChange={showPage} />
        </>
      )}
      {count > 0 && (
        <div className="records-pending" role="status">
          <strong>
            {t('records.pending', {
              added: edits.added.length,
              changed: edits.updated.size,
              deleted: edits.deleted.size,
            })}
          </strong>
          {problems.size > 0 && <span>{t('records.problemRows', { n: problems.size })}</span>}
          <button type="button" className="link-button" onClick={() => setDialog('list')}>
            {t('records.showChanges')}
          </button>
          <div className="records-pending-actions">
            <Button size="sm" variant="secondary" onClick={() => setDialog('discard')}>
              {t('records.discardAll')}
            </Button>
            <Button size="sm" onClick={() => setDialog('apply')}>
              {t('records.apply')}
            </Button>
          </div>
        </div>
      )}

      {dialog === 'apply' && (
        <ConfirmDialog
          title={t('records.applyTitle')}
          confirmLabel={t('records.apply')}
          onConfirm={() => apply()}
          onClose={() => setDialog(null)}
        >
          {t('records.applyText', {
            name,
            added: edits.added.length,
            changed: edits.updated.size,
            deleted: edits.deleted.size,
          })}
          {uncertain && <Alert variant="warning">{t('records.maybeApplied')}</Alert>}
        </ConfirmDialog>
      )}
      {dialog === 'discard' && (
        <ConfirmDialog
          title={t('records.discardTitle')}
          confirmLabel={t('records.discardAll')}
          onConfirm={() => {
            dispatch({ type: 'clear' })
            setApplyError(undefined)
            setUncertain(false)
            return Promise.resolve()
          }}
          onClose={() => setDialog(null)}
        >
          {t('records.discardText', { n: count })}
        </ConfirmDialog>
      )}
      {dialog === 'list' && count > 0 && (
        <ChangeList
          definition={definition}
          edits={edits}
          onRevert={(id) => dispatch({ type: 'revert', id })}
          onDetail={(id) => setDialog({ detail: id })}
          onClose={() => setDialog(null)}
        />
      )}
      {detailId !== undefined && (detailRow || edits.added.some((row) => row.id === detailId)) && (
        <RowDetail
          definition={definition}
          id={detailId}
          row={detailRow}
          changes={edits.updated.get(detailId)?.values ?? edits.added.find((row) => row.id === detailId)?.values ?? {}}
          problems={problems.get(detailId) ?? []}
          deleted={edits.deleted.has(detailId)}
          uncertain={uncertain}
          onSet={(column, value, rowBase) => dispatch({ type: 'set', id: detailId, base: rowBase, column, value })}
          onUnset={(column) => dispatch({ type: 'unset', id: detailId, column })}
          onPick={(column, rowBase) => setPicking({ id: detailId, base: rowBase, column })}
          onSave={() => apply(detailId)}
          onClose={() => closeDetail(detailId)}
        />
      )}
      {dialog === 'export' && rows.latest && (
        <CsvExport path="/api/records/export" query={query} name={table} onClose={() => setDialog(null)}>
          <p>{t('records.exportText', { n: rows.latest.total.toLocaleString() })}</p>
          {count > 0 && <p>{t('records.exportPending')}</p>}
        </CsvExport>
      )}
      {dialog === 'import' && (
        <CsvImport definition={definition} pending={count > 0} onImported={imported} onClose={() => setDialog(null)} />
      )}
      {picking && pickingColumn?.reference && (
        <ReferencePicker
          definition={definition}
          column={pickingColumn}
          current={(currentValues(edits, picking.id) ?? picking.base?.values)?.[picking.column]}
          onPick={picked}
          onClose={() => setPicking(null)}
        />
      )}
      {edits.conflicts.size > 0 && (
        <ConflictDialog
          definition={definition}
          edits={edits}
          onRebase={(id) => {
            dispatch({ type: 'rebase', id })
            setApplyError(undefined)
            rows.reload()
          }}
          onDrop={(id) => {
            dispatch({ type: 'revert', id })
            setApplyError(undefined)
            rows.reload()
          }}
          onClose={() => dispatch({ type: 'postpone' })}
        />
      )}
    </Page>
  )
}

/** 保存できたか分からない終わり方か（REC-023）。応答が届かなかったときと、対象DB の確定の途中で切れたとき */
function isUncertain({ problem }: ApiError): boolean {
  return problem.code === NETWORK || problem.code === 'RESULT_UNKNOWN'
}

/** 反映できなかったことの知らせ。行ごとの理由は、セルと変更の一覧に出す。 */
function ApplyError(props: { error: ApiError; count: number; onReload: () => void }) {
  const { t } = useTranslation()
  const { error, count } = props
  if (error.problem.code === 'REVISION_CHANGED') {
    return (
      <Alert
        variant="warning"
        title={t('records.outdatedTitle')}
        action={{ label: t('records.reloadDefinition'), onClick: props.onReload }}
      >
        {t('records.outdatedText')}
      </Alert>
    )
  }
  if (isUncertain(error)) {
    return (
      <Alert variant="warning" title={t('records.uncertainTitle')}>
        {t('records.uncertainText')}
      </Alert>
    )
  }
  // 誤りを全部直したら、知らせも消す
  if (error.problem.rowErrors?.some((entry) => entry.index !== null)) {
    return count === 0 ? null : (
      <Alert variant="danger" title={t('records.rejectedTitle', { n: count })}>
        {t('records.rejectedText')}
      </Alert>
    )
  }
  return <ErrorAlert error={error} />
}
