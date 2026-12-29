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
import i18n from 'i18next'
import { initReactI18next } from 'react-i18next'
import { en } from './en'
import { ja } from './ja'

export type Language = 'ja' | 'en'
const STORAGE_KEY = 'ms-language'

declare module 'i18next' {
  interface CustomTypeOptions {
    defaultNS: 'translation'
    resources: { translation: typeof ja }
  }
}

/** 覚えてある言語、無ければブラウザの言語。どちらでもなければ日本語。 */
export function initialLanguage(): Language {
  const candidates = [readStored(), ...navigator.languages.map((tag) => tag.slice(0, 2).toLowerCase())]
  return candidates.find((value): value is Language => value === 'ja' || value === 'en') ?? 'ja'
}

function readStored(): string | null {
  try {
    return localStorage.getItem(STORAGE_KEY)
  } catch {
    return null
  }
}

export function currentLanguage(): Language {
  return i18n.language === 'en' ? 'en' : 'ja'
}

export function changeLanguage(language: Language): void {
  try {
    localStorage.setItem(STORAGE_KEY, language)
  } catch {
    // 覚えられなくても、今の画面は切り替える
  }
  void i18n.changeLanguage(language)
}

i18n.on('languageChanged', (language) => {
  document.documentElement.lang = language
})

void i18n.use(initReactI18next).init({
  lng: initialLanguage(),
  fallbackLng: false,
  resources: { ja: { translation: ja }, en: { translation: en } },
  // React が文字を無害にするので、二重に変換しない
  interpolation: { escapeValue: false },
})

export default i18n
