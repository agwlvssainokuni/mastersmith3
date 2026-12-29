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
import { Button, FormField, Select, TextInput, useToast } from 'make-you-chic-ui'
import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import type { User } from '../../api/client'
import { savePreferences, type Preferences } from '../../app/preferences'
import { useUser } from '../../app/session'
import { LanguageSelect } from '../../components/LanguageSelect'
import { Page } from '../../components/Page'
import { fieldText } from '../../components/problemText'
import { ErrorAlert } from '../../components/Status'
import { useSubmit } from '../../components/useSubmit'
import { browserTimeZone } from '../../components/value'

const THEMES = ['system', 'light', 'dark'] as const
const FONT_SIZES = ['sm', 'md', 'lg'] as const
const TIME_ZONES = [...new Set(['UTC', ...Intl.supportedValuesOf('timeZone')])]

/** 自分の設定（USR-030）。 */
export function PreferencesPage() {
  const user = useUser()
  // 利用者のメニューから言語やテーマを変えたときに、入力欄を今の値にそろえる
  return <PreferencesForm key={JSON.stringify(user)} user={user} />
}

function PreferencesForm({ user }: { user: User }) {
  const { t } = useTranslation()
  const toast = useToast()
  const [values, setValues] = useState<Preferences>(user)
  const { running, error, run } = useSubmit()
  const set = <K extends keyof Preferences>(field: K, value: Preferences[K]) =>
    setValues((previous) => ({ ...previous, [field]: value }))
  const submit = async (event: FormEvent) => {
    event.preventDefault()
    if (await run(() => savePreferences(values))) {
      toast.show({ message: t('preferences.saved'), variant: 'success' })
    }
  }
  return (
    <Page title={t('preferences.title')}>
      <form className="stack form-narrow" noValidate onSubmit={(event) => void submit(event)}>
        {error && error.problem.code !== 'VALIDATION_FAILED' && <ErrorAlert error={error} />}
        <FormField label={t('profile.email')}>
          <TextInput value={user.email} readOnly />
        </FormField>
        <FormField label={t('profile.displayName')} required error={fieldText(error, 'displayName', t)}>
          <TextInput autoComplete="name" value={values.displayName} onChange={(value) => set('displayName', value)} />
        </FormField>
        <FormField label={t('profile.language')}>
          <LanguageSelect value={values.language} onChange={(value) => set('language', value)} />
        </FormField>
        <FormField label={t('preferences.theme')}>
          <Select
            value={values.theme}
            options={THEMES.map((theme) => ({ value: theme, label: t(`preferences.themes.${theme}`) }))}
            onChange={(value) => set('theme', value as Preferences['theme'])}
          />
        </FormField>
        <FormField label={t('preferences.fontSize')}>
          <Select
            value={values.fontSize}
            options={FONT_SIZES.map((size) => ({ value: size, label: t(`preferences.fontSizes.${size}`) }))}
            onChange={(value) => set('fontSize', value as Preferences['fontSize'])}
          />
        </FormField>
        <FormField
          label={t('preferences.timeZone')}
          helperText={t('preferences.timeZoneHelp')}
          error={fieldText(error, 'timeZone', t)}
        >
          <Select
            value={values.timeZone ?? ''}
            options={[
              { value: '', label: t('preferences.timeZoneBrowser', { zone: browserTimeZone() }) },
              ...TIME_ZONES.map((zone) => ({ value: zone, label: zone })),
            ]}
            onChange={(value) => set('timeZone', value === '' ? null : value)}
          />
        </FormField>
        <div>
          <Button type="submit" loading={running}>
            {t('common.save')}
          </Button>
        </div>
      </form>
    </Page>
  )
}
