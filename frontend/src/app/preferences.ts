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
import { useTheme } from 'make-you-chic-ui'
import { useEffect } from 'react'
import { call, updateUser, type User } from '../api/client'
import { changeLanguage } from '../i18n'

export type Preferences = Pick<User, 'displayName' | 'language' | 'theme' | 'fontSize' | 'timeZone'>

/** 一部だけを変えて保存し、画面に反映する（USR-030）。 */
export async function savePreferences(changes: Partial<Preferences>): Promise<void> {
  // 変えていない項目は送らない。別の端末や管理者が変えた値を、古い値に戻さないため
  const { displayName, language, theme, fontSize, timeZone } = changes
  const body = { displayName, language, theme, fontSize, timeZone: timeZone === null ? '' : timeZone }
  updateUser(await call<User>('PUT', '/api/me/preferences', body))
}

/** 利用者の言語・テーマ・文字の大きさを、画面に当てる。 */
export function useAppliedPreferences({ language, theme, fontSize }: User): void {
  const { setTheme, setFontSize } = useTheme()

  useEffect(() => changeLanguage(language), [language])
  useEffect(() => setFontSize(fontSize), [fontSize, setFontSize])
  useEffect(() => {
    if (theme !== 'system') {
      setTheme(theme)
      return undefined
    }
    const dark = window.matchMedia('(prefers-color-scheme: dark)')
    const apply = () => setTheme(dark.matches ? 'dark' : 'light')
    apply()
    dark.addEventListener('change', apply)
    return () => dark.removeEventListener('change', apply)
  }, [theme, setTheme])
}
