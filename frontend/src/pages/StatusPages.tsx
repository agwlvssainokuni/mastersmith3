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
import { Alert, Button } from 'make-you-chic-ui'
import { useTranslation } from 'react-i18next'
import { useNavigate } from 'react-router'
import { Page } from '../components/Page'

export function NotFoundPage() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  return (
    <Page title={t('common.notFoundTitle')}>
      <p>{t('common.notFoundDetail')}</p>
      <div>
        <Button variant="secondary" onClick={() => void navigate('/')}>
          {t('common.backHome')}
        </Button>
      </div>
    </Page>
  )
}

/** 画面の組み立てに失敗したとき。真っ白にしない。 */
export function CrashPage() {
  const { t } = useTranslation()
  return (
    <div className="standalone">
      <Alert
        variant="danger"
        title={t('common.crashTitle')}
        action={{ label: t('common.reload'), onClick: () => window.location.reload() }}
      >
        {t('common.crashDetail')}
      </Alert>
    </div>
  )
}
