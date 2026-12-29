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

import './DslPage.css'
import { Alert, Button, Textarea, useToast } from 'make-you-chic-ui'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { call, download, sendText } from '../../api/client'
import type { DslPreview, DslRevision, DslStatus } from '../../api/types'
import { useApi } from '../../api/useApi'
import { useWorkspace } from '../../app/workspace'
import { ConfirmDialog } from '../../components/ConfirmDialog'
import { FileField } from '../../components/FileField'
import { Page } from '../../components/Page'
import { ErrorAlert, Loadable } from '../../components/Status'
import { useDateTime } from '../../components/useDateTime'
import { useSubmit } from '../../components/useSubmit'
import { DslErrors } from './DslErrors'
import { DslPreviewView } from './DslPreviewView'

const PATH = '/api/admin/dsl'

/** ファイルの名前に付ける、識別の先頭 */
const short = (hash: string) => hash.slice(0, 8)

/** DSL の管理（UI-041・DSL-030〜034）。 */
export function DslPage() {
  const { t } = useTranslation()
  const toast = useToast()
  const workspace = useWorkspace()
  const status = useApi<DslStatus>({ method: 'GET', path: PATH })
  const previewId = status.latest?.preview?.previewId
  const preview = useApi<DslPreview>(
    previewId ? { method: 'GET', path: `${PATH}/preview?${new URLSearchParams({ id: previewId })}` } : null,
  )
  const history = useApi<DslRevision[]>({ method: 'GET', path: `${PATH}/revisions` })
  const [confirming, setConfirming] = useState<'apply' | 'discard' | null>(null)
  const { running, error, run } = useSubmit()

  const submitted = () => {
    toast.show({ message: t('dsl.submittedDone'), variant: 'success' })
    status.reload()
  }
  const submit = (work: () => Promise<unknown>) =>
    void run(async () => {
      await work()
      submitted()
    })
  const apply = async () => {
    await call('POST', `${PATH}/apply`, { previewId })
    toast.show({ message: t('dsl.appliedDone'), variant: 'success' })
    status.reload()
    history.reload()
    workspace.reload()
  }
  const discard = async () => {
    await call('DELETE', `${PATH}/preview`)
    toast.show({ message: t('dsl.discarded'), variant: 'success' })
    status.reload()
  }

  return (
    <Page title={t('dsl.title')}>
      <Loadable state={status}>
        {(current) => (
          <>
            <Applied status={current} />
            <Start status={current} running={running} onSubmit={submit} />
            {error && (error.dslErrors ? <DslErrors error={error} /> : <ErrorAlert error={error} />)}
            <section className="dsl-section" aria-label={t('dsl.preview')}>
              <div className="dsl-heading">
                <h2>{t('dsl.preview')}</h2>
                {current.preview && (
                  <div className="dsl-actions">
                    <Button
                      size="sm"
                      variant="ghost"
                      onClick={() =>
                        void run(() =>
                          download(`${PATH}/preview/download`, `dsl-${short(current.preview?.hash ?? '')}.yaml`),
                        )
                      }
                    >
                      {t('dsl.download')}
                    </Button>
                    <Button size="sm" variant="secondary" onClick={() => setConfirming('discard')}>
                      {t('dsl.discard')}
                    </Button>
                    <Button size="sm" disabled={preview.data === undefined} onClick={() => setConfirming('apply')}>
                      {t('dsl.apply')}
                    </Button>
                  </div>
                )}
              </div>
              {current.preview ? (
                <>
                  <Revision revision={current.preview} />
                  <Loadable state={preview}>{(loaded) => <DslPreviewView preview={loaded} />}</Loadable>
                </>
              ) : (
                <p className="muted">{t('dsl.noPreview')}</p>
              )}
            </section>
            <section className="dsl-section" aria-label={t('dsl.history')}>
              <h2>{t('dsl.history')}</h2>
              <Loadable state={history}>
                {(revisions) => (
                  <History
                    revisions={revisions}
                    appliedId={current.applied?.id}
                    running={running}
                    onRestore={(id) => submit(() => call('POST', `${PATH}/revisions/${id}/restore`))}
                    onDownload={({ id, hash }) =>
                      void run(() => download(`${PATH}/revisions/${id}/download`, `dsl-${short(hash)}.yaml`))
                    }
                  />
                )}
              </Loadable>
            </section>
          </>
        )}
      </Loadable>
      {confirming === 'apply' && (
        <ConfirmDialog
          title={t('dsl.applyTitle')}
          confirmLabel={t('dsl.apply')}
          onConfirm={apply}
          onClose={() => setConfirming(null)}
        >
          {t('dsl.applyText')}
        </ConfirmDialog>
      )}
      {confirming === 'discard' && (
        <ConfirmDialog
          title={t('dsl.discardTitle')}
          confirmLabel={t('dsl.discard')}
          onConfirm={discard}
          onClose={() => setConfirming(null)}
        >
          {t('dsl.discardText')}
        </ConfirmDialog>
      )}
    </Page>
  )
}

function Applied({ status }: { status: DslStatus }) {
  const { t } = useTranslation()
  const { state, applied, droppedMenuItems } = status
  return (
    <section className="dsl-section" aria-label={t('dsl.applied')}>
      <h2>{t('dsl.applied')}</h2>
      {state === 'UNREADABLE' && (
        <Alert variant="danger" title={t('dsl.unreadableTitle')}>
          {t('dsl.unreadableText')}
        </Alert>
      )}
      {applied ? <Revision revision={applied} /> : <p className="muted">{t('dsl.notApplied')}</p>}
      {droppedMenuItems > 0 && <Alert variant="warning">{t('dsl.dropped', { n: droppedMenuItems })}</Alert>}
    </section>
  )
}

/** 版の識別・出どころ・日時・人 */
function Revision({ revision }: { revision: DslRevision }) {
  const { t } = useTranslation()
  const dateTime = useDateTime()
  const { hash, source, submittedAt, submittedBy, appliedAt, appliedBy } = revision
  return (
    <dl className="dsl-revision">
      <dt>{t('dsl.hash')}</dt>
      <dd className="mono" title={hash}>
        {short(hash)}
      </dd>
      <dt>{t('dsl.source')}</dt>
      <dd>{t(`dsl.sources.${source}`)}</dd>
      <dt>{t('dsl.submitted')}</dt>
      <dd>{t('dsl.by', { at: dateTime(submittedAt), name: submittedBy ?? '–' })}</dd>
      {appliedAt && (
        <>
          <dt>{t('dsl.appliedAt')}</dt>
          <dd>{t('dsl.by', { at: dateTime(appliedAt), name: appliedBy ?? '–' })}</dd>
        </>
      )}
    </dl>
  )
}

interface StartProps {
  status: DslStatus
  running: boolean
  onSubmit: (work: () => Promise<unknown>) => void
}

/** 新しい DSL の始め方（対象DB から・ファイル・貼り付け） */
function Start({ status, running, onSubmit }: StartProps) {
  const { t } = useTranslation()
  const [way, setWay] = useState<'upload' | 'paste' | null>(null)
  const [file, setFile] = useState<File | null>(null)
  const [text, setText] = useState('')
  const send = (source: 'UPLOAD' | 'PASTE', body: string | File) =>
    onSubmit(() => sendText(`${PATH}/preview?${new URLSearchParams({ source })}`, body, 'application/yaml'))
  return (
    <section className="dsl-section" aria-label={t('dsl.start')}>
      <h2>{t('dsl.start')}</h2>
      <p className="muted">
        {t('dsl.startText')} {status.preview && t('dsl.replaces')}{' '}
        <a className="link-button" href="/dsl/dsl-schema-v2.json" target="_blank" rel="noreferrer">
          {t('dsl.schema')}
        </a>
      </p>
      <div className="dsl-actions">
        <Button
          size="sm"
          variant="secondary"
          disabled={!status.targetConfigured}
          loading={running && way === null}
          title={status.targetConfigured ? undefined : t('dsl.targetNotConfigured')}
          onClick={() => {
            setWay(null)
            onSubmit(() => call('POST', `${PATH}/preview/generate`))
          }}
        >
          {t('dsl.generate')}
        </Button>
        <Button size="sm" variant="secondary" aria-expanded={way === 'upload'} onClick={() => setWay('upload')}>
          {t('dsl.upload')}
        </Button>
        <Button size="sm" variant="secondary" aria-expanded={way === 'paste'} onClick={() => setWay('paste')}>
          {t('dsl.paste')}
        </Button>
      </div>
      {!status.targetConfigured && <p className="muted">{t('dsl.targetNotConfigured')}</p>}
      {way === 'upload' && (
        <div className="dsl-input">
          <FileField label={t('yaml.file')} accept=".yaml,.yml" onChange={setFile} />
          <Button size="sm" disabled={file === null} loading={running} onClick={() => file && send('UPLOAD', file)}>
            {t('dsl.submit')}
          </Button>
        </div>
      )}
      {way === 'paste' && (
        <div className="dsl-input">
          <Textarea aria-label={t('dsl.text')} className="mono" rows={12} value={text} onChange={setText} />
          <Button size="sm" disabled={text.trim() === ''} loading={running} onClick={() => send('PASTE', text)}>
            {t('dsl.submit')}
          </Button>
        </div>
      )}
    </section>
  )
}

interface HistoryProps {
  revisions: DslRevision[]
  appliedId: number | undefined
  running: boolean
  onRestore: (id: number) => void
  onDownload: (revision: DslRevision) => void
}

function History({ revisions, appliedId, running, onRestore, onDownload }: HistoryProps) {
  const { t } = useTranslation()
  const dateTime = useDateTime()
  if (revisions.length === 0) return <p className="muted">{t('dsl.noHistory')}</p>
  return (
    <table className="list-table" aria-label={t('dsl.history')}>
      <thead>
        <tr>
          <th>{t('dsl.appliedAt')}</th>
          <th>{t('audit.actorUserId')}</th>
          <th>{t('dsl.hash')}</th>
          <th>{t('dsl.source')}</th>
          <th aria-label={t('grid.actions')} />
        </tr>
      </thead>
      <tbody>
        {revisions.map((revision) => {
          const at = revision.appliedAt ? dateTime(revision.appliedAt) : '–'
          return (
            <tr key={revision.id}>
              <td className="nowrap">
                {at} {revision.id === appliedId && <strong>{t('dsl.current')}</strong>}
              </td>
              <td>{revision.appliedBy ?? '–'}</td>
              <td className="mono" title={revision.hash}>
                {short(revision.hash)}
              </td>
              <td>{t(`dsl.sources.${revision.source}`)}</td>
              <td>
                <div className="list-table-actions">
                  <Button
                    size="sm"
                    variant="ghost"
                    aria-label={t('dsl.downloadOf', { at })}
                    onClick={() => onDownload(revision)}
                  >
                    {t('dsl.download')}
                  </Button>
                  <Button
                    size="sm"
                    variant="secondary"
                    disabled={running}
                    aria-label={t('dsl.restoreOf', { at })}
                    onClick={() => onRestore(revision.id)}
                  >
                    {t('dsl.restore')}
                  </Button>
                </div>
              </td>
            </tr>
          )
        })}
      </tbody>
    </table>
  )
}
