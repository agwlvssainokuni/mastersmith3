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
import { FormField, TextInput } from 'make-you-chic-ui'
import { useTranslation } from 'react-i18next'
import type { ApiError } from '../api/problem'
import { fieldText } from './problemText'
import { usePublicSettings } from '../app/settings'

export interface NewPasswordFieldsProps {
  /** API の項目の名前。確認の項目は、この後ろに Confirmation を付けたもの */
  field: 'password' | 'newPassword'
  password: string
  confirmation: string
  onPassword: (value: string) => void
  onConfirmation: (value: string) => void
  error: ApiError | undefined
}

/** 新しいパスワードと確認の入力欄。登録・再設定・変更で同じ決まりを見せる（USR-001）。 */
export function NewPasswordFields(props: NewPasswordFieldsProps) {
  const { t } = useTranslation()
  const settings = usePublicSettings()
  const minLength = settings.data?.passwordMinLength
  return (
    <>
      <FormField
        label={t(props.field === 'password' ? 'profile.password' : 'profile.newPassword')}
        required
        error={fieldText(props.error, props.field, t)}
        helperText={minLength === undefined ? undefined : t('profile.passwordHelp', { n: minLength })}
      >
        <TextInput type="password" autoComplete="new-password" value={props.password} onChange={props.onPassword} />
      </FormField>
      <FormField
        label={t('profile.passwordConfirmation')}
        required
        error={fieldText(props.error, `${props.field}Confirmation`, t)}
      >
        <TextInput
          type="password"
          autoComplete="new-password"
          value={props.confirmation}
          onChange={props.onConfirmation}
        />
      </FormField>
    </>
  )
}
