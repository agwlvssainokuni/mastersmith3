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
import { Card } from 'make-you-chic-ui'
import { useEffect, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { changeLanguage, currentLanguage } from '../i18n'

/** ログインの前の画面の枠。 */
export function Standalone({ title, children }: { title: string; children: ReactNode }) {
  const { t } = useTranslation()
  useEffect(() => {
    document.title = `${title} - ${t('app.name')}`
  }, [title, t])
  return (
    <main className="standalone">
      <h1>{t('app.name')}</h1>
      <Card>
        <h2 className="standalone-title">{title}</h2>
        {children}
      </Card>
      <div>
        <button
          type="button"
          className="link-button"
          onClick={() => changeLanguage(currentLanguage() === 'ja' ? 'en' : 'ja')}
        >
          {t('shell.otherLanguage')}
        </button>
      </div>
    </main>
  )
}
