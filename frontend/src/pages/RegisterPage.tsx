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
import { Button, FormField, TextInput } from 'make-you-chic-ui'
import { useEffect, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { useNavigate } from 'react-router'
import { call } from '../api/client'
import { useApi } from '../api/useApi'
import { LanguageSelect } from '../components/LanguageSelect'
import { NewPasswordFields } from '../components/NewPasswordFields'
import { fieldText } from '../components/problemText'
import { Standalone } from '../components/Standalone'
import { ErrorAlert, Loading } from '../components/Status'
import { useSubmit } from '../components/useSubmit'
import { changeLanguage, currentLanguage, type Language } from '../i18n'
import { InvalidLink } from './InvalidLink'
import { useLinkToken } from './linkToken'
import type { LoginState } from './LoginPage'

interface Invited {
  email: string
  language: Language
}

/** 招待のリンクからの登録（USR-014）。 */
export function RegisterPage() {
  const { t } = useTranslation()
  const token = useLinkToken()
  const invited = useApi<Invited>({ method: 'POST', path: '/api/registration/verify', body: { token } })
  const language = invited.data?.language
  // 招待の言語で画面を出す
  useEffect(() => {
    if (language) changeLanguage(language)
  }, [language])
  return (
    <Standalone title={t('register.title')}>
      {invited.error ? (
        <InvalidLink error={invited.error} />
      ) : invited.data ? (
        <RegisterForm token={token} invited={invited.data} />
      ) : (
        <Loading />
      )}
    </Standalone>
  )
}

function RegisterForm({ token, invited }: { token: string; invited: Invited }) {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const [displayName, setDisplayName] = useState('')
  const [password, setPassword] = useState('')
  const [confirmation, setConfirmation] = useState('')
  const { running, error, run } = useSubmit()

  if (error?.problem.code === 'NOT_FOUND') return <InvalidLink error={error} />
  const submit = async (event: FormEvent) => {
    event.preventDefault()
    const done = await run(() =>
      call('POST', '/api/registration/complete', {
        token,
        displayName,
        password,
        passwordConfirmation: confirmation,
        language: currentLanguage(),
      }),
    )
    const state: LoginState = { done: 'register', email: invited.email }
    if (done) void navigate('/login', { state, replace: true })
  }
  return (
    <form className="stack" noValidate onSubmit={(event) => void submit(event)}>
      <p>{t('register.intro')}</p>
      {error && error.problem.code !== 'VALIDATION_FAILED' && <ErrorAlert error={error} />}
      <FormField label={t('profile.email')}>
        <TextInput type="email" autoComplete="username" value={invited.email} readOnly />
      </FormField>
      <FormField label={t('profile.displayName')} required error={fieldText(error, 'displayName', t)}>
        <TextInput autoComplete="name" value={displayName} onChange={setDisplayName} />
      </FormField>
      <NewPasswordFields
        field="password"
        password={password}
        confirmation={confirmation}
        onPassword={setPassword}
        onConfirmation={setConfirmation}
        error={error}
      />
      <FormField label={t('profile.language')}>
        <LanguageSelect value={currentLanguage()} onChange={changeLanguage} />
      </FormField>
      <Button type="submit" loading={running}>
        {t('register.submit')}
      </Button>
    </form>
  )
}
