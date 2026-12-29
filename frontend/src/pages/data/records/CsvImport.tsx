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
import { Alert, Button, Modal } from 'make-you-chic-ui'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { call } from '../../../api/client'
import type { CsvImported, TableDefinition } from '../../../api/types'
import { FileField } from '../../../components/FileField'
import { LocatedErrors } from '../../../components/LocatedErrors'
import { ErrorAlert } from '../../../components/Status'
import { useSubmit } from '../../../components/useSubmit'
import { useRecordTexts } from './useRecordTable'

export interface CsvImportProps {
  definition: TableDefinition
  /** 未反映の変更があるか。あれば、混ざらないように止める */
  pending: boolean
  onImported: (result: CsvImported) => void
  onClose: () => void
}

/** CSV を調べて、未反映の変更として読み込む（REC-041）。ここでは対象DB に書かない。 */
export function CsvImport(props: CsvImportProps) {
  const { t } = useTranslation()
  const { definition } = props
  const { problemOf } = useRecordTexts(definition)
  const [file, setFile] = useState<File | null>(null)
  const [same, setSame] = useState<number>()
  const { running, error, run } = useSubmit()
  const errors = error?.problem.errors

  const check = (chosen: File) => {
    setSame(undefined)
    void run(async () => {
      const form = new FormData()
      form.append('file', chosen)
      form.append('schema', definition.schema)
      form.append('table', definition.name)
      form.append('definitionVersion', definition.version)
      const result = await call<CsvImported>('POST', '/api/records/import', form)
      if (result.added.length + result.changed.length === 0) setSame(result.unchanged)
      else props.onImported(result)
    })
  }

  return (
    <Modal
      open
      onClose={props.onClose}
      title={t('records.importTitle')}
      size="lg"
      closeLabel={t('common.close')}
      closeOnBackdropClick={false}
    >
      <div className="stack">
        {props.pending ? (
          <Alert variant="warning">{t('records.importPending')}</Alert>
        ) : (
          <>
            {errors ? (
              <LocatedErrors
                errors={errors}
                total={error.problem.errorCount}
                describe={({ location, reason }) => problemOf({ column: location, reason })}
              />
            ) : (
              error && <ErrorAlert error={error} />
            )}
            {same !== undefined && <Alert variant="info">{t('records.importSame', { n: same })}</Alert>}
            <p>{t('records.importIntro')}</p>
            <p className="muted">{t('records.importHelp')}</p>
            <FileField label={t('yaml.file')} accept=".csv" onChange={setFile} />
          </>
        )}
      </div>
      <div className="button-row">
        <Button variant="secondary" onClick={props.onClose}>
          {t(props.pending ? 'common.close' : 'common.cancel')}
        </Button>
        {!props.pending && (
          <Button disabled={file === null} loading={running} onClick={() => file && check(file)}>
            {t('records.importRead')}
          </Button>
        )}
      </div>
    </Modal>
  )
}
