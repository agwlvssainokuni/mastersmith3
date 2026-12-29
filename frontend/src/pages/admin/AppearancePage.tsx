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
import './AppearancePage.css'
import { Alert, Badge, Button, RadioGroup, TextInput, useTheme, useToast } from 'make-you-chic-ui'
import { useEffect, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { call } from '../../api/client'
import type { Appearance } from '../../api/types'
import { usePublicSettings } from '../../app/settings'
import { Page } from '../../components/Page'
import { ErrorAlert, Loadable } from '../../components/Status'
import { useSubmit } from '../../components/useSubmit'

const BRANDS: Appearance['brand'][] = ['blue', 'green', 'purple', 'orange']
const FONTS: Appearance['fontFamily'][] = ['sans', 'serif']

/** アプリ全体の外観（UI-020）。 */
export function AppearancePage() {
  const { t } = useTranslation()
  const settings = usePublicSettings()
  return (
    <Page title={t('appearance.title')}>
      <Loadable state={settings}>
        {({ appearance }) => <AppearanceForm saved={appearance} onSaved={settings.reload} />}
      </Loadable>
    </Page>
  )
}

function AppearanceForm({ saved, onSaved }: { saved: Appearance; onSaved: () => void }) {
  const { t } = useTranslation()
  const toast = useToast()
  const { setBrand, setFontFamily } = useTheme()
  const [draft, setDraft] = useState(saved)
  const { running, error, run } = useSubmit()
  const { brand, fontFamily } = saved
  // 選んだものを、この画面を開いている間だけ全体に当てる。離れるか保存したら、保存してある外観にする
  useEffect(() => {
    setBrand(draft.brand)
    setFontFamily(draft.fontFamily)
    return () => {
      setBrand(brand)
      setFontFamily(fontFamily)
    }
  }, [draft, brand, fontFamily, setBrand, setFontFamily])
  const submit = async (event: FormEvent) => {
    event.preventDefault()
    if (await run(async () => void (await call('PUT', '/api/admin/appearance', draft)))) {
      toast.show({ message: t('appearance.saved'), variant: 'success' })
      onSaved()
    }
  }
  const changed = draft.brand !== brand || draft.fontFamily !== fontFamily
  return (
    <div className="appearance">
      <form className="stack" onSubmit={(event) => void submit(event)}>
        <p>{t('appearance.intro')}</p>
        {error && <ErrorAlert error={error} />}
        <fieldset className="appearance-brands">
          <legend>{t('appearance.brand')}</legend>
          {BRANDS.map((name) => (
            <label key={name}>
              <input
                type="radio"
                name="brand"
                value={name}
                checked={draft.brand === name}
                onChange={() => setDraft({ ...draft, brand: name })}
              />
              <span className={`appearance-swatch appearance-swatch--${name}`} aria-hidden="true" />
              {t(`appearance.brands.${name}`)}
            </label>
          ))}
        </fieldset>
        <RadioGroup
          name="fontFamily"
          legend={t('appearance.font')}
          value={draft.fontFamily}
          onChange={(value) => setDraft({ ...draft, fontFamily: value as Appearance['fontFamily'] })}
          options={FONTS.map((name) => ({ value: name, label: t(`appearance.fonts.${name}`) }))}
        />
        <div className="button-row button-row--top appearance-buttons">
          <Button type="submit" loading={running} disabled={!changed}>
            {t('common.save')}
          </Button>
          <Button type="button" variant="secondary" disabled={!changed} onClick={() => setDraft(saved)}>
            {t('appearance.revert')}
          </Button>
        </div>
      </form>
      <section className="appearance-sample stack" aria-label={t('appearance.sample')}>
        <h2>{t('appearance.sample')}</h2>
        <p>
          {t('appearance.sampleText')} <span className="mono">SELECT * FROM orders</span>
        </p>
        <div className="appearance-row">
          <Button type="button">{t('appearance.sampleButton')}</Button>
          <Button type="button" variant="secondary">
            {t('appearance.sampleButton')}
          </Button>
          <button type="button" className="link-button">
            {t('appearance.sampleLink')}
          </button>
          <Badge variant="primary">{t('appearance.sampleBadge')}</Badge>
        </div>
        <TextInput aria-label={t('appearance.sampleInput')} defaultValue={t('appearance.sampleInput')} />
        <Alert variant="info" title={t('appearance.sampleAlert')}>
          {t('appearance.sampleText')}
        </Alert>
      </section>
    </div>
  )
}
