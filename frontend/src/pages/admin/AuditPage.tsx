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
import { Badge, Button, Modal, Select, TextInput } from 'make-you-chic-ui'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import type { AuditDetail, AuditOptions, AuditRow, PageOf } from '../../api/types'
import { useApi } from '../../api/useApi'
import { useUser } from '../../app/session'
import { FilterField, FilterGrid } from '../../components/FilterField'
import { Page } from '../../components/Page'
import { Pager } from '../../components/Pager'
import { Loadable } from '../../components/Status'
import { useDateTime, zoneNote } from '../../components/useDateTime'
import { useDebounced } from '../../components/useDebounced'
import { browserTimeZone, toInstant } from '../../components/value'
import { AuditDetailView } from './AuditDetailView'
import { reasonOf, typeText } from './auditText'

/** 絞り込みの欄。空の文字は、絞り込まないこと */
const NO_FILTER = { from: '', to: '', type: '', result: '', actorUserId: '', target: '' }
type Filter = typeof NO_FILTER

const orNull = (value: string) => (value === '' ? null : value)

const named = (entries: { id: number; name: string }[] = []) =>
  entries.map((entry) => ({ value: String(entry.id), label: entry.name }))

/** 監査の記録（UI-030）。 */
export function AuditPage() {
  const { t, i18n } = useTranslation()
  const timeZone = useUser().timeZone ?? browserTimeZone()
  const [filter, setFilter] = useState<Filter>(NO_FILTER)
  const [page, setPage] = useState(1)
  const [detail, setDetail] = useState<number | null>(null)
  const used = useDebounced(filter)
  const options = useApi<AuditOptions>({ method: 'GET', path: '/api/admin/audit/options' })
  const found = useApi<PageOf<AuditRow>>({
    method: 'POST',
    path: '/api/admin/audit/search',
    body: {
      from: used.from === '' ? null : toInstant(used.from, timeZone),
      to: used.to === '' ? null : toInstant(used.to, timeZone, true),
      type: orNull(used.type),
      result: orNull(used.result),
      actorUserId: orNull(used.actorUserId),
      target: orNull(used.target),
      page,
    },
  })
  const set = (patch: Partial<Filter>) => {
    setFilter((previous) => ({ ...previous, ...patch }))
    setPage(1)
  }
  const select = (name: keyof Filter, choices: { value: string; label: string }[]) => (
    <FilterField label={t(`audit.${name}`)}>
      {(id) => (
        <Select
          id={id}
          value={filter[name]}
          options={[{ value: '', label: t('common.all') }, ...choices]}
          onChange={(value) => set({ [name]: value })}
        />
      )}
    </FilterField>
  )
  const types = (options.latest?.types ?? [])
    .map((type) => ({ value: type, label: typeText(type, t) }))
    .toSorted((a, b) => a.label.localeCompare(b.label, i18n.language))

  return (
    <Page title={t('audit.title')}>
      <FilterGrid>
        <FilterField label={t('audit.from')}>
          {(id) => <TextInput id={id} type="datetime-local" value={filter.from} onChange={(from) => set({ from })} />}
        </FilterField>
        <FilterField label={t('audit.to')}>
          {(id) => <TextInput id={id} type="datetime-local" value={filter.to} onChange={(to) => set({ to })} />}
        </FilterField>
        {select('type', types)}
        {select('result', [
          { value: 'SUCCESS', label: t('common.succeeded') },
          { value: 'FAILURE', label: t('common.failed') },
        ])}
        {select('actorUserId', named(options.latest?.users))}
        <FilterField label={t('audit.target')}>
          {(id) => <TextInput id={id} value={filter.target} onChange={(target) => set({ target })} />}
        </FilterField>
      </FilterGrid>
      <p className="muted">{zoneNote(timeZone, t)}</p>
      <Loadable state={found}>
        {(result) =>
          result.total === 0 ? (
            <p className="muted">{t('audit.empty')}</p>
          ) : (
            <>
              <AuditTable rows={result.items} onDetail={setDetail} />
              <Pager page={page} size={result.size} total={result.total} onChange={setPage} />
            </>
          )
        }
      </Loadable>
      {detail !== null && <DetailDialog id={detail} onClose={() => setDetail(null)} />}
    </Page>
  )
}

function Outcome({ row }: { row: AuditRow }) {
  const { t } = useTranslation()
  return (
    <>
      <Badge variant={row.result === 'SUCCESS' ? 'success' : 'danger'}>
        {t(row.result === 'SUCCESS' ? 'common.succeeded' : 'common.failed')}
      </Badge>
      {row.reason && <div className="muted">{reasonOf(row.reason, t)}</div>}
    </>
  )
}

function AuditTable({ rows, onDetail }: { rows: AuditRow[]; onDetail: (id: number) => void }) {
  const { t } = useTranslation()
  const dateTime = useDateTime()
  return (
    <table className="list-table" aria-label={t('audit.title')}>
      <thead>
        <tr>
          <th>{t('audit.occurredAt')}</th>
          <th>{t('audit.type')}</th>
          <th>{t('audit.result')}</th>
          <th>{t('audit.actorUserId')}</th>
          <th>{t('audit.target')}</th>
          <th aria-label={t('grid.actions')} />
        </tr>
      </thead>
      <tbody>
        {rows.map((row) => (
          <tr key={row.id}>
            <td className="nowrap">{dateTime(row.occurredAt)}</td>
            <td>{typeText(row.type, t)}</td>
            <td>
              <Outcome row={row} />
            </td>
            <td>{row.actor ?? '–'}</td>
            <td className="audit-target">{row.target ?? '–'}</td>
            <td>
              <Button size="sm" variant="ghost" onClick={() => onDetail(row.id)}>
                {t('common.detail')}
              </Button>
            </td>
          </tr>
        ))}
      </tbody>
    </table>
  )
}

function DetailDialog({ id, onClose }: { id: number; onClose: () => void }) {
  const { t } = useTranslation()
  const dateTime = useDateTime()
  const found = useApi<AuditDetail>({ method: 'GET', path: `/api/admin/audit/${id}` })
  return (
    <Modal open onClose={onClose} title={t('audit.detailTitle')} size="lg" closeLabel={t('common.close')}>
      <Loadable state={found}>
        {({ event, detail, traceId }) => (
          <div className="stack">
            <dl className="audit-detail">
              <dt>{t('audit.occurredAt')}</dt>
              <dd>{dateTime(event.occurredAt)}</dd>
              <dt>{t('audit.type')}</dt>
              <dd>{typeText(event.type, t)}</dd>
              <dt>{t('audit.result')}</dt>
              <dd>
                <Outcome row={event} />
              </dd>
              <dt>{t('audit.actorUserId')}</dt>
              <dd>{event.actor ?? t('audit.unknownActor')}</dd>
              {event.target && (
                <>
                  <dt>{t('audit.target')}</dt>
                  <dd>{event.target}</dd>
                </>
              )}
            </dl>
            <AuditDetailView type={event.type} detail={detail} />
            {traceId && <p className="muted">{t('common.traceId', { id: traceId })}</p>}
          </div>
        )}
      </Loadable>
      <div className="button-row">
        <Button variant="secondary" onClick={onClose}>
          {t('common.close')}
        </Button>
      </div>
    </Modal>
  )
}
