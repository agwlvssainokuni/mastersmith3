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

import './AssignDialog.css'
import { Badge, Button, Checkbox, FormField, Modal, TextInput, useToast } from 'make-you-chic-ui'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import type { Loaded } from '../../api/useApi'
import { ErrorAlert, Loadable } from '../../components/Status'
import { useSubmit } from '../../components/useSubmit'

const SHOWN = 50

/** 並べる1件。利用者かグループ */
export interface Entry {
  key: string
  name: string
  /** 名前の後ろに添える文字（メールアドレスなど） */
  note?: string
  /** 名前の前に付ける印（「グループ」など） */
  mark?: string
  /** 停止中の利用者か */
  suspended?: boolean
}

export interface AssignDialogProps {
  title: string
  texts: {
    current: string
    nobody: string
    candidates: string
    search: string
    noCandidates: string
    more: (count: number) => string
    add: (count: number) => string
    added: (count: number) => string
    remove: string
    removed: (name: string) => string
  }
  /** 今入っているもの */
  current: { state: Loaded<unknown>; entries: Entry[] }
  /** ほかから来ていて、ここでは外せないもの。note に出どころを書く */
  inherited?: { title: string; entries: Entry[] }
  /** 選べるもの。今入っているものは、ここから除いて出す */
  choices: { state: Loaded<unknown>; entries: Entry[] }
  onAdd: (keys: string[]) => Promise<void>
  onRemove: (key: string) => Promise<void>
  /** 変わった後 */
  onChanged: () => void
  onClose: () => void
}

/** 入れる・外すの窓。左に今入っているもの、右に入れられるものを並べる。 */
export function AssignDialog({ title, texts, current, inherited, choices, ...props }: AssignDialogProps) {
  const { t } = useTranslation()
  const toast = useToast()
  const [text, setText] = useState('')
  const [selected, setSelected] = useState(new Set<string>())
  const { running, error, run } = useSubmit()

  const changed = (message: string) => {
    toast.show({ message, variant: 'success' })
    props.onChanged()
  }
  const remove = (entry: Entry) =>
    void run(async () => {
      await props.onRemove(entry.key)
      changed(texts.removed(entry.name))
    })
  const add = () =>
    void run(async () => {
      await props.onAdd([...selected])
      setSelected(new Set())
      changed(texts.added(selected.size))
    })
  const select = (key: string, on: boolean) =>
    setSelected((previous) => {
      const next = new Set(previous)
      if (on) next.add(key)
      else next.delete(key)
      return next
    })

  const joined = new Set(current.entries.map((entry) => entry.key))
  const keyword = text.trim().toLowerCase()
  const candidates = choices.entries.filter(
    (entry) => !joined.has(entry.key) && `${entry.name} ${entry.note ?? ''}`.toLowerCase().includes(keyword),
  )
  return (
    <Modal open onClose={props.onClose} title={title} size="lg" closeLabel={t('common.close')}>
      <div className="stack">
        {error && <ErrorAlert error={error} />}
        <div className="assign">
          <section>
            <h3>{texts.current}</h3>
            <Loadable state={current.state}>
              {() =>
                current.entries.length === 0 ? (
                  <p className="muted">{texts.nobody}</p>
                ) : (
                  <ul className="assign-list">
                    {current.entries.map((entry) => (
                      <li key={entry.key}>
                        <EntryName entry={entry} />
                        <Button size="sm" variant="ghost" disabled={running} onClick={() => remove(entry)}>
                          {texts.remove}
                        </Button>
                      </li>
                    ))}
                  </ul>
                )
              }
            </Loadable>
            {inherited && inherited.entries.length > 0 && (
              <>
                <h3 className="assign-inherited">{inherited.title}</h3>
                <ul className="assign-list" aria-label={inherited.title}>
                  {inherited.entries.map((entry) => (
                    <li key={entry.key}>
                      <EntryName entry={entry} />
                    </li>
                  ))}
                </ul>
              </>
            )}
          </section>
          <section>
            <h3>{texts.candidates}</h3>
            <FormField label={texts.search}>
              <TextInput value={text} onChange={setText} />
            </FormField>
            <Loadable state={choices.state}>
              {() => (
                <>
                  <ul className="assign-list">
                    {candidates.slice(0, SHOWN).map((entry) => (
                      <li key={entry.key}>
                        <Checkbox
                          label={[
                            entry.mark && `${entry.mark}:`,
                            entry.name,
                            entry.note && `<${entry.note}>`,
                            entry.suspended && `(${t('users.suspended')})`,
                          ]
                            .filter(Boolean)
                            .join(' ')}
                          checked={selected.has(entry.key)}
                          onChange={(on) => select(entry.key, on)}
                        />
                      </li>
                    ))}
                  </ul>
                  {candidates.length === 0 && <p className="muted">{texts.noCandidates}</p>}
                </>
              )}
            </Loadable>
            {candidates.length > SHOWN && <p className="muted">{texts.more(candidates.length - SHOWN)}</p>}
            <div className="button-row">
              <Button size="sm" disabled={selected.size === 0} loading={running} onClick={add}>
                {texts.add(selected.size)}
              </Button>
            </div>
          </section>
        </div>
      </div>
    </Modal>
  )
}

function EntryName({ entry }: { entry: Entry }) {
  const { t } = useTranslation()
  return (
    <span className="assign-name">
      {entry.mark && <Badge variant="secondary">{entry.mark}</Badge>} {entry.name}{' '}
      <span className="muted">{entry.note}</span>{' '}
      {entry.suspended && <Badge variant="danger">{t('users.suspended')}</Badge>}
    </span>
  )
}
