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
import { call } from '../../api/client'
import { fieldText } from '../../components/problemText'
import { ErrorAlert } from '../../components/Status'
import { useSubmit } from '../../components/useSubmit'

export interface NameDialogProps {
  title: string
  /** 名前の欄の見出し */
  label: string
  /** 作るときに POST する道。名前を変えるときは、この後ろに番号を付けて PUT する */
  path: string
  /** 名前を変えるもの。作るときは null */
  target: { id: number; name: string } | null
  onSaved: (name: string) => void
  onClose: () => void
}

/** グループとロールの、作成と名前の変更 */
export function NameDialog({ title, label, path, target, onSaved, onClose }: NameDialogProps) {
  const { t } = useTranslation()
  const [name, setName] = useState(target?.name ?? '')
  const { running, error, run } = useSubmit()
  const submit = async (event: FormEvent) => {
    event.preventDefault()
    const done = await run(() =>
      target === null ? call('POST', path, { name }) : call('PUT', `${path}/${target.id}`, { name }),
    )
    if (done) onSaved(name.trim())
  }
  return (
    <Modal open onClose={onClose} title={title} size="sm" closeLabel={t('common.close')} closeOnBackdropClick={false}>
      <form className="stack" noValidate onSubmit={(event) => void submit(event)}>
        {error && error.problem.code !== 'VALIDATION_FAILED' && <ErrorAlert error={error} />}
        <FormField label={label} required error={fieldText(error, 'name', t)}>
          <TextInput value={name} onChange={setName} />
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
