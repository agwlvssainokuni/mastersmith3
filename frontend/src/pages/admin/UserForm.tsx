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
import { Button, FormField, Modal, TextInput } from 'make-you-chic-ui'
import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { call, updateUser, type User } from '../../api/client'
import type { UserRow } from '../../api/types'
import { useUser } from '../../app/session'
import { LanguageSelect } from '../../components/LanguageSelect'
import { fieldText } from '../../components/problemText'
import { ErrorAlert } from '../../components/Status'
import { useSubmit } from '../../components/useSubmit'

export interface UserFormProps {
  user: UserRow
  onSaved: (displayName: string) => void
  onClose: () => void
}

/** 氏名と言語の編集（USR-021）。 */
export function UserForm({ user, onSaved, onClose }: UserFormProps) {
  const { t } = useTranslation()
  const me = useUser()
  const [displayName, setDisplayName] = useState(user.displayName)
  const [language, setLanguage] = useState(user.language)
  const { running, error, run } = useSubmit()
  const submit = async (event: FormEvent) => {
    event.preventDefault()
    const done = await run(async () => {
      await call('PUT', `/api/admin/users/${user.id}`, { displayName, language })
      // 自分を直したときは、上のバーの名前と画面の言語にも反映する
      if (user.id === me.id) updateUser(await call<User>('GET', '/api/me/preferences'))
    })
    if (done) onSaved(displayName.trim())
  }
  return (
    <Modal
      open
      onClose={onClose}
      title={t('users.editTitle')}
      closeLabel={t('common.close')}
      closeOnBackdropClick={false}
    >
      <form className="stack" noValidate onSubmit={(event) => void submit(event)}>
        {error && error.problem.code !== 'VALIDATION_FAILED' && <ErrorAlert error={error} />}
        <FormField label={t('profile.email')}>
          <TextInput value={user.email} readOnly />
        </FormField>
        <FormField label={t('profile.displayName')} required error={fieldText(error, 'displayName', t)}>
          <TextInput value={displayName} onChange={setDisplayName} />
        </FormField>
        <FormField label={t('profile.language')}>
          <LanguageSelect value={language} onChange={setLanguage} />
        </FormField>
        <div className="button-row">
          <Button type="button" variant="secondary" onClick={onClose}>
            {t('common.cancel')}
          </Button>
          <Button type="submit" loading={running}>
            {t('common.save')}
          </Button>
        </div>
      </form>
    </Modal>
  )
}
