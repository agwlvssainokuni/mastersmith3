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
import { createContext, useContext, useEffect, type ReactNode } from 'react'
import type { PublicSettings } from '../api/types'
import { useApi, type Loaded } from '../api/useApi'

const SettingsContext = createContext<Loaded<PublicSettings> | null>(null)

/** ログインの前にも要る設定を読み、外観（UI-020）を画面に当てる。 */
export function SettingsProvider({ children }: { children: ReactNode }) {
  const settings = useApi<PublicSettings>({ method: 'GET', path: '/api/public-settings' })
  const { setBrand, setFontFamily } = useTheme()
  const brand = settings.latest?.appearance.brand
  const fontFamily = settings.latest?.appearance.fontFamily
  // 当てた外観はブラウザにも残り、次に開くときは画面が出る前に効く（theme-init.js）
  useEffect(() => {
    if (brand) setBrand(brand)
  }, [brand, setBrand])
  useEffect(() => {
    if (fontFamily) setFontFamily(fontFamily)
  }, [fontFamily, setFontFamily])
  return <SettingsContext value={settings}>{children}</SettingsContext>
}

export function usePublicSettings(): Loaded<PublicSettings> {
  const settings = useContext(SettingsContext)
  if (settings === null) throw new Error('SettingsProvider の中で使う')
  return settings
}
