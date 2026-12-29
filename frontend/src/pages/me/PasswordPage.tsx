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
import { Button, FormField, TextInput, useToast } from 'make-you-chic-ui'
import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { acceptSession, call, type SessionBody } from '../../api/client'
import { useUser } from '../../app/session'
import { NewPasswordFields } from '../../components/NewPasswordFields'
import { Page } from '../../components/Page'
import { fieldText } from '../../components/problemText'
import { ErrorAlert } from '../../components/Status'
import { useSubmit } from '../../components/useSubmit'

/** パスワードの変更（USR-031）。この端末は、新しいログインを受け取って使い続ける。 */
export function PasswordPage() {
  const { t } = useTranslation()
  const toast = useToast()
  const { email } = useUser()
  const [current, setCurrent] = useState('')
  const [password, setPassword] = useState('')
  const [confirmation, setConfirmation] = useState('')
  const { running, error, run } = useSubmit()
  const submit = async (event: FormEvent) => {
    event.preventDefault()
    const done = await run(async () =>
      acceptSession(
        await call<SessionBody>('POST', '/api/me/password', {
          currentPassword: current,
          newPassword: password,
          newPasswordConfirmation: confirmation,
        }),
      ),
    )
    if (!done) return
    setCurrent('')
    setPassword('')
    setConfirmation('')
    toast.show({ message: t('password.done'), variant: 'success' })
  }
  return (
    <Page title={t('password.title')}>
      <form className="stack form-narrow" noValidate onSubmit={(event) => void submit(event)}>
        <p className="muted">{t('password.note')}</p>
        {error && error.problem.code !== 'VALIDATION_FAILED' && <ErrorAlert error={error} />}
        {/* パスワードの管理の道具が、どの利用者のものか分かるようにする */}
        <input type="text" autoComplete="username" value={email} readOnly hidden />
        <FormField
          label={t('password.current')}
          required
          error={
            error?.reasonOf('currentPassword') === 'MISMATCH'
              ? t('password.currentMismatch')
              : fieldText(error, 'currentPassword', t)
          }
        >
          <TextInput type="password" autoComplete="current-password" value={current} onChange={setCurrent} />
        </FormField>
        <NewPasswordFields
          field="newPassword"
          password={password}
          confirmation={confirmation}
          onPassword={setPassword}
          onConfirmation={setConfirmation}
          error={error}
        />
        <div>
          <Button type="submit" loading={running}>
            {t('password.submit')}
          </Button>
        </div>
      </form>
    </Page>
  )
}
