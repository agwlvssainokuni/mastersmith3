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
import { Button, Modal } from 'make-you-chic-ui'
import { useTranslation } from 'react-i18next'
import type { RowValues, TableDefinition } from '../../../api/types'
import type { Edits } from './edits'
import { useRecordTexts } from './useRecordTable'
import { ValueText } from './ValueText'
import { ScrollList } from '../../../components/ScrollList'

export interface ChangeListProps {
  definition: TableDefinition
  edits: Edits
  onRevert: (id: string) => void
  onDetail: (id: string) => void
  onClose: () => void
}

/** 未反映の変更の一覧（REC-020）。見えていないページの分も含めて、すべてを確かめられる。 */
export function ChangeList({ definition, edits, onRevert, onDetail, onClose }: ChangeListProps) {
  const { t } = useTranslation()
  const { timeZone, nameOf, problemOf, keyText } = useRecordTexts(definition)
  const entries = [
    ...edits.added.map(({ id, values }) => ({ id, kind: 'added' as const, values, before: undefined })),
    ...[...edits.updated].map(([id, { base, values }]) => ({
      id,
      kind: 'changed' as const,
      values,
      before: base.values,
    })),
    ...[...edits.deleted].map(([id]) => ({ id, kind: 'deleted' as const, values: {} as RowValues, before: undefined })),
  ]
  return (
    <Modal open onClose={onClose} title={t('records.changes')} size="lg" closeLabel={t('common.close')}>
      <ScrollList>
        <table className="list-table" aria-label={t('records.changes')}>
          <thead>
            <tr>
              <th>{t('records.operation')}</th>
              <th>{t('records.row')}</th>
              <th>{t('records.contents')}</th>
              <th aria-label={t('grid.actions')} />
            </tr>
          </thead>
          <tbody>
            {entries.map(({ id, kind, values, before }) => (
              <tr key={id}>
                <td className="nowrap">{t(`records.states.${kind}`)}</td>
                <td>{keyText(id)}</td>
                <td>
                  {definition.columns
                    .filter((column) => values[column.name] !== undefined)
                    .map((column) => (
                      <div key={column.name}>
                        {nameOf(column)}:{' '}
                        {before && (
                          <>
                            <span className="records-diff-old">
                              <ValueText column={column} value={before[column.name]} timeZone={timeZone} />
                            </span>{' '}
                            →{' '}
                          </>
                        )}
                        <strong>
                          <ValueText column={column} value={values[column.name]} timeZone={timeZone} />
                        </strong>
                      </div>
                    ))}
                  {edits.problems.get(id)?.map((problem) => {
                    const column = definition.columns.find((entry) => entry.name === problem.column)
                    return (
                      <div key={`${problem.column}/${problem.reason}`} className="records-detail-problem">
                        {column && `${nameOf(column)}: `}
                        {problemOf(problem)}
                      </div>
                    )
                  })}
                </td>
                <td>
                  <div className="list-table-actions">
                    <Button size="sm" variant="ghost" onClick={() => onDetail(id)}>
                      {t('records.detail')}
                    </Button>
                    <Button size="sm" variant="ghost" onClick={() => onRevert(id)}>
                      {t('records.revert')}
                    </Button>
                  </div>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </ScrollList>
      <div className="button-row">
        <Button variant="secondary" onClick={onClose}>
          {t('common.close')}
        </Button>
      </div>
    </Modal>
  )
}
