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
import { Button, Select } from 'make-you-chic-ui'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import type { MainLevel } from '../../api/types'

const LEVELS: MainLevel[] = ['READ', 'FULL', 'NONE']

/** 選んだテーブルと列に、同じ権限をまとめて付ける（ROL-020）。 */
export function PermissionBulk(props: { count: number; onApply: (value: string | null) => void; onClear: () => void }) {
  const { t } = useTranslation()
  const [value, setValue] = useState<string>('READ')
  return (
    <div className="permissions-bulk">
      <strong>{t('permissions.selected', { n: props.count })}</strong>
      <div className="permissions-bulk-select">
        <Select
          aria-label={t('permissions.bulkLevel')}
          value={value}
          options={[
            ...LEVELS.map((level) => ({
              value: level,
              label: t('permissions.bulkTo', { level: t(`permissions.level.${level}`) }),
            })),
            { value: '', label: t('permissions.bulkUnset') },
          ]}
          onChange={setValue}
        />
      </div>
      <Button size="sm" onClick={() => props.onApply(value === '' ? null : value)}>
        {t('permissions.bulkApply')}
      </Button>
      <Button size="sm" variant="ghost" onClick={props.onClear}>
        {t('permissions.bulkClear')}
      </Button>
    </div>
  )
}
