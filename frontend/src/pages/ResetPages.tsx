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
import { Alert, Button, FormField, TextInput } from 'make-you-chic-ui'
import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate } from 'react-router'
import { call } from '../api/client'
import { useApi } from '../api/useApi'
import { NewPasswordFields } from '../components/NewPasswordFields'
import { fieldText } from '../components/problemText'
import { Standalone } from '../components/Standalone'
import { ErrorAlert, Loading } from '../components/Status'
import { useSubmit } from '../components/useSubmit'
import { InvalidLink } from './InvalidLink'
import { useLinkToken } from './linkToken'
import type { LoginState } from './LoginPage'

/** パスワードの再設定を頼む（USR-032）。登録しているかは、この画面からは分からない。 */
export function ResetRequestPage() {
  const { t } = useTranslation()
  const [email, setEmail] = useState('')
  const [requested, setRequested] = useState(false)
  const { running, error, run } = useSubmit()
  const submit = async (event: FormEvent) => {
    event.preventDefault()
    if (await run(() => call('POST', '/api/password-reset/request', { email }))) setRequested(true)
  }
  return (
    <Standalone title={t('reset.requestTitle')}>
      <div className="stack">
        {requested ? (
          <Alert variant="success">{t('reset.requested')}</Alert>
        ) : (
          <form className="stack" noValidate onSubmit={(event) => void submit(event)}>
            <p>{t('reset.requestIntro')}</p>
            {error && error.problem.code !== 'VALIDATION_FAILED' && <ErrorAlert error={error} />}
            <FormField label={t('profile.email')} error={fieldText(error, 'email', t)}>
              <TextInput type="email" autoComplete="username" value={email} onChange={setEmail} />
            </FormField>
            <Button type="submit" loading={running}>
              {t('reset.requestSubmit')}
            </Button>
          </form>
        )}
        <Link className="link-button" to="/login">
          {t('link.toLogin')}
        </Link>
      </div>
    </Standalone>
  )
}

/** メールのリンクから、新しいパスワードを決める。 */
export function ResetPasswordPage() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const token = useLinkToken()
  const verified = useApi<void>({ method: 'POST', path: '/api/password-reset/verify', body: { token } })
  const [password, setPassword] = useState('')
  const [confirmation, setConfirmation] = useState('')
  const { running, error, run } = useSubmit()
  const invalid = verified.error ?? (error?.problem.code === 'NOT_FOUND' ? error : undefined)

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    const done = await run(() =>
      call('POST', '/api/password-reset/complete', { token, password, passwordConfirmation: confirmation }),
    )
    const state: LoginState = { done: 'reset' }
    if (done) void navigate('/login', { state, replace: true })
  }
  return (
    <Standalone title={t('reset.title')}>
      {invalid ? (
        <InvalidLink error={invalid} />
      ) : verified.loading ? (
        <Loading />
      ) : (
        <form className="stack" noValidate onSubmit={(event) => void submit(event)}>
          {error && error.problem.code !== 'VALIDATION_FAILED' && <ErrorAlert error={error} />}
          <NewPasswordFields
            field="password"
            password={password}
            confirmation={confirmation}
            onPassword={setPassword}
            onConfirmation={setConfirmation}
            error={error}
          />
          <Button type="submit" loading={running}>
            {t('reset.submit')}
          </Button>
        </form>
      )}
    </Standalone>
  )
}
