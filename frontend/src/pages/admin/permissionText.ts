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
import type { TFunction } from 'i18next'
import type { PermissionValues } from '../../api/types'

/** 設定の中身を、1行の文字にする。例「設定: 変える・行の追加: 許可」 */
export function permissionText(values: PermissionValues | null, t: TFunction): string {
  if (values === null) return t('permissions.unsetShort')
  const switched = (value: boolean) => t(value ? 'permissions.allow' : 'permissions.deny')
  return [
    values.main !== null && `${t('permissions.values.main')}: ${t(`permissions.level.${values.main}`)}`,
    values.create !== null && `${t('permissions.values.create')}: ${switched(values.create)}`,
    values.delete !== null && `${t('permissions.values.delete')}: ${switched(values.delete)}`,
  ]
    .filter(Boolean)
    .join(' / ')
}
