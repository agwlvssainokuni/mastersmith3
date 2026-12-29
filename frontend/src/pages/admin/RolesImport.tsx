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

import { Alert, Button, Modal, useToast } from 'make-you-chic-ui'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { call } from '../../api/client'
import type { RolesPreview } from '../../api/types'
import { FileField } from '../../components/FileField'
import { LocatedErrors } from '../../components/LocatedErrors'
import { ErrorAlert } from '../../components/Status'
import { useSubmit } from '../../components/useSubmit'
import { RoleChanges } from './RoleChanges'

const PATH = '/api/admin/roles/import'
const WARNINGS = 10

const form = (file: File) => {
  const data = new FormData()
  data.append('file', file)
  return data
}

/** ロールと権限の YAML の取込（ROL-041）。ファイルを選ぶ → 調べる → 変わるところを見る → 置き換える、の順に進める。 */
export function RolesImport({ onDone, onClose }: { onDone: () => void; onClose: () => void }) {
  const { t } = useTranslation()
  const toast = useToast()
  const [file, setFile] = useState<File | null>(null)
  const [preview, setPreview] = useState<RolesPreview | null>(null)
  const { running, error, run } = useSubmit()
  const errors = error?.problem.errors
  const total = preview === null ? 0 : preview.created + preview.added + preview.changed + preview.removed

  const check = (chosen: File) =>
    void run(async () => setPreview(await call<RolesPreview>('POST', `${PATH}/preview`, form(chosen))))
  const apply = (chosen: File, { revision }: RolesPreview) =>
    void run(async () => {
      await call('POST', `${PATH}?${new URLSearchParams({ revision })}`, form(chosen))
      toast.show({ message: t('permissions.imported'), variant: 'success' })
      onDone()
    })

  return (
    <Modal
      open
      onClose={onClose}
      title={t('permissions.importTitle')}
      size="lg"
      closeLabel={t('common.close')}
      closeOnBackdropClick={false}
    >
      <div className="stack">
        {errors ? <LocatedErrors errors={errors} /> : error && <ErrorAlert error={error} />}
        {preview === null ? (
          <>
            <p>{t('permissions.importIntro')}</p>
            <FileField label={t('yaml.file')} accept=".yaml,.yml" onChange={setFile} />
          </>
        ) : (
          <>
            <p>{total === 0 ? t('yaml.noChange') : t('yaml.summary', { ...preview, roles: undefined })}</p>
            <Contents preview={preview} />
          </>
        )}
      </div>
      <div className="button-row">
        {preview !== null && (
          <Button
            variant="ghost"
            className="button-row-start"
            disabled={running}
            onClick={() => {
              setPreview(null)
              setFile(null)
            }}
          >
            {t('yaml.other')}
          </Button>
        )}
        <Button variant="secondary" onClick={onClose}>
          {t('common.cancel')}
        </Button>
        {preview === null ? (
          <Button disabled={file === null} loading={running} onClick={() => file && check(file)}>
            {t('yaml.check')}
          </Button>
        ) : (
          <Button
            variant="danger"
            disabled={total === 0}
            loading={running}
            onClick={() => file && apply(file, preview)}
          >
            {t('yaml.apply')}
          </Button>
        )}
      </div>
    </Modal>
  )
}

function Contents({ preview }: { preview: RolesPreview }) {
  const { t } = useTranslation()
  const { roles, untouched, warningCount, warnings } = preview
  const hidden =
    preview.added + preview.changed + preview.removed - roles.reduce((sum, role) => sum + role.changes.length, 0)
  return (
    <>
      {warningCount > 0 && (
        <Alert variant="warning" title={t('yaml.warningTitle', { n: warningCount })}>
          {t('yaml.warningText')}
          <div className="mono">
            {warnings
              .slice(0, WARNINGS)
              .map((warning) => warning.scope)
              .join(', ')}
            {warningCount > WARNINGS && ` ${t('common.more', { n: warningCount - WARNINGS })}`}
          </div>
        </Alert>
      )}
      <RoleChanges roles={roles} />
      {hidden > 0 && <p className="muted">{t('common.more', { n: hidden })}</p>}
      {untouched.length > 0 && <p className="muted">{t('yaml.untouched', { names: untouched.join(', ') })}</p>}
    </>
  )
}
