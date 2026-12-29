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
import { Link, Navigate, useLocation, useSearchParams } from 'react-router'
import { login } from '../api/client'
import { safeNext, useSession } from '../app/session'
import { fieldText } from '../components/problemText'
import { Standalone } from '../components/Standalone'
import { ErrorAlert, Loading } from '../components/Status'
import { useSubmit } from '../components/useSubmit'
import { usePublicSettings } from '../app/settings'

/** 登録や再設定の画面から、ログインの画面へ渡すもの */
export interface LoginState {
  done: 'register' | 'reset'
  email?: string
}

export function LoginPage() {
  const { t } = useTranslation()
  const session = useSession()
  const [params] = useSearchParams()
  const from = useLocation().state as LoginState | null
  const settings = usePublicSettings()
  const [email, setEmail] = useState(from?.email ?? '')
  const [password, setPassword] = useState('')
  const { running, error, run } = useSubmit()

  if (session.status === 'starting') return <Loading />
  if (session.status === 'signed-in') return <Navigate to={safeNext(params.get('next'))} replace />

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    if (!(await run(() => login(email, password)))) setPassword('')
  }

  return (
    <Standalone title={t('login.title')}>
      {/* 入力の確かめはサーバーの理由で示す。ブラウザの吹き出しは使わない */}
      <form className="stack" noValidate onSubmit={(event) => void submit(event)}>
        {from && !error && <Alert variant="success">{t(`${from.done}.done`)}</Alert>}
        {error && error.problem.code !== 'VALIDATION_FAILED' && <ErrorAlert error={error} />}
        <FormField label={t('login.email')} error={fieldText(error, 'email', t)}>
          <TextInput type="email" autoComplete="username" value={email} onChange={setEmail} />
        </FormField>
        <FormField label={t('login.password')} error={fieldText(error, 'password', t)}>
          <TextInput type="password" autoComplete="current-password" value={password} onChange={setPassword} />
        </FormField>
        <Button type="submit" loading={running}>
          {t('login.submit')}
        </Button>
        {settings.data?.mailAvailable && (
          <Link className="link-button" to="/password-reset/request">
            {t('login.forgot')}
          </Link>
        )}
      </form>
    </Standalone>
  )
}
