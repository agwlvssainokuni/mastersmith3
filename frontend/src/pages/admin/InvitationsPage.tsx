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
import { Alert, Badge, Button, FormField, Modal, TextInput, useToast } from 'make-you-chic-ui'
import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { useSearchParams } from 'react-router'
import { call } from '../../api/client'
import type { InvitationRow, PageOf } from '../../api/types'
import { useApi } from '../../api/useApi'
import { useUser } from '../../app/session'
import { ConfirmDialog } from '../../components/ConfirmDialog'
import { LanguageSelect } from '../../components/LanguageSelect'
import { Page } from '../../components/Page'
import { Pager } from '../../components/Pager'
import { fieldText } from '../../components/problemText'
import { ErrorAlert, Loadable } from '../../components/Status'
import { useDateTime } from '../../components/useDateTime'
import { useSubmit } from '../../components/useSubmit'
import { usePublicSettings } from '../../app/settings'

const MAIL_VARIANT = { SENDING: 'secondary', SENT: 'success', FAILED: 'danger' } as const

/** 招待の管理（USR-011・USR-012）。 */
export function InvitationsPage() {
  const { t } = useTranslation()
  const toast = useToast()
  const [params, setParams] = useSearchParams()
  const page = Math.max(1, Number(params.get('page')) || 1)
  const settings = usePublicSettings()
  const invitations = useApi<PageOf<InvitationRow>>({ method: 'GET', path: `/api/admin/invitations?page=${page}` })
  const [inviting, setInviting] = useState(false)
  const [cancelling, setCancelling] = useState<InvitationRow | null>(null)
  const { running, error, run } = useSubmit()
  const noMail = settings.data?.mailAvailable === false

  /** 招待は作れていても、メールを送れていないことがある。どちらかを必ず伝える */
  const report = (email: string, mailSent: boolean) => {
    toast.show(
      mailSent
        ? { message: t('invitations.sent', { email }), variant: 'success' }
        : { message: t('invitations.sendFailed'), variant: 'warning', duration: 10_000 },
    )
    invitations.reload()
  }
  const resend = (invitation: InvitationRow) =>
    run(async () => {
      const { mailSent } = await call<{ mailSent: boolean }>('POST', `/api/admin/invitations/${invitation.id}/resend`)
      report(invitation.email, mailSent)
    })

  return (
    <Page
      title={t('invitations.title')}
      actions={
        <Button disabled={noMail} onClick={() => setInviting(true)}>
          {t('invitations.add')}
        </Button>
      }
    >
      {noMail && <Alert variant="warning">{t('invitations.noMail')}</Alert>}
      {error && <ErrorAlert error={error} />}
      <Loadable state={invitations}>
        {(result) =>
          result.total === 0 ? (
            <p className="muted">{t('invitations.empty')}</p>
          ) : (
            <>
              <InvitationTable
                invitations={result.items}
                busy={running || noMail}
                onResend={(invitation) => void resend(invitation)}
                onCancel={setCancelling}
              />
              <Pager
                page={page}
                size={result.size}
                total={result.total}
                onChange={(next) => setParams(next === 1 ? {} : { page: String(next) })}
              />
            </>
          )
        }
      </Loadable>
      {inviting && (
        <InviteDialog
          onClose={() => setInviting(false)}
          onInvited={(email, mailSent) => {
            setInviting(false)
            report(email, mailSent)
          }}
        />
      )}
      {cancelling && (
        <ConfirmDialog
          title={t('invitations.cancelTitle', { email: cancelling.email })}
          confirmLabel={t('invitations.cancel')}
          onConfirm={async () => {
            await call('POST', `/api/admin/invitations/${cancelling.id}/cancel`)
            toast.show({ message: t('invitations.cancelled', { email: cancelling.email }), variant: 'success' })
            invitations.reload()
          }}
          onClose={() => setCancelling(null)}
        >
          {t('invitations.cancelText')}
        </ConfirmDialog>
      )}
    </Page>
  )
}

interface InvitationTableProps {
  invitations: InvitationRow[]
  busy: boolean
  onResend: (invitation: InvitationRow) => void
  onCancel: (invitation: InvitationRow) => void
}

function InvitationTable({ invitations, busy, onResend, onCancel }: InvitationTableProps) {
  const { t } = useTranslation()
  const dateTime = useDateTime()
  return (
    <table className="list-table" aria-label={t('invitations.title')}>
      <thead>
        <tr>
          <th>{t('profile.email')}</th>
          <th>{t('profile.language')}</th>
          <th>{t('invitations.mail')}</th>
          <th>{t('invitations.expiresAt')}</th>
          <th>{t('invitations.invitedBy')}</th>
          <th>{t('invitations.invitedAt')}</th>
          <th aria-label={t('grid.actions')} />
        </tr>
      </thead>
      <tbody>
        {invitations.map((invitation) => (
          <tr key={invitation.id}>
            <td>{invitation.email}</td>
            <td>{t(`profile.languages.${invitation.language}`)}</td>
            <td>
              <Badge variant={MAIL_VARIANT[invitation.mailStatus]}>
                {t(`invitations.mails.${invitation.mailStatus}`)}
              </Badge>
            </td>
            <td className="nowrap">
              {dateTime(invitation.expiresAt)}{' '}
              {invitation.expired && <Badge variant="danger">{t('invitations.expired')}</Badge>}
            </td>
            <td>{invitation.invitedBy}</td>
            <td className="nowrap">{dateTime(invitation.invitedAt)}</td>
            <td>
              <div className="list-table-actions">
                <Button size="sm" variant="secondary" disabled={busy} onClick={() => onResend(invitation)}>
                  {t('invitations.resend')}
                </Button>
                <Button size="sm" variant="ghost" onClick={() => onCancel(invitation)}>
                  {t('invitations.cancel')}
                </Button>
              </div>
            </td>
          </tr>
        ))}
      </tbody>
    </table>
  )
}

function InviteDialog(props: { onInvited: (email: string, mailSent: boolean) => void; onClose: () => void }) {
  const { t } = useTranslation()
  const [email, setEmail] = useState('')
  const [language, setLanguage] = useState(useUser().language)
  const { running, error, run } = useSubmit()
  const submit = (event: FormEvent) => {
    event.preventDefault()
    void run(async () => {
      const { mailSent } = await call<{ mailSent: boolean }>('POST', '/api/admin/invitations', { email, language })
      props.onInvited(email.trim(), mailSent)
    })
  }
  return (
    <Modal
      open
      onClose={props.onClose}
      title={t('invitations.addTitle')}
      closeLabel={t('common.close')}
      closeOnBackdropClick={false}
    >
      <form className="stack" noValidate onSubmit={submit}>
        <p>{t('invitations.addIntro')}</p>
        {error && error.problem.code !== 'VALIDATION_FAILED' && <ErrorAlert error={error} />}
        <FormField label={t('profile.email')} required error={fieldText(error, 'email', t)}>
          <TextInput type="email" autoComplete="off" value={email} onChange={setEmail} />
        </FormField>
        <FormField label={t('profile.language')} helperText={t('invitations.languageHelp')}>
          <LanguageSelect value={language} onChange={setLanguage} />
        </FormField>
        <div className="button-row">
          <Button type="button" variant="secondary" onClick={props.onClose}>
            {t('common.cancel')}
          </Button>
          <Button type="submit" loading={running}>
            {t('invitations.add')}
          </Button>
        </div>
      </form>
    </Modal>
  )
}
