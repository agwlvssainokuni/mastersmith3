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
import { ja } from '../../i18n/ja'

export type AuditType = keyof typeof ja.audit.types
type Reason = keyof typeof ja.audit.reasons
type DetailName = keyof typeof ja.audit.details
type FieldName = keyof typeof ja.audit.fields

const has = <T extends object>(texts: T, key: string): key is Extract<keyof T, string> => Object.hasOwn(texts, key)

/** 監査の種類の名前（COM-032）。知らない種類は、そのまま出す */
export function typeText(type: string, t: TFunction): string {
  return has(ja.audit.types, type) ? t(`audit.types.${type satisfies AuditType}`) : type
}

export function reasonOf(reason: string, t: TFunction): string {
  return has(ja.audit.reasons, reason) ? t(`audit.reasons.${reason satisfies Reason}`) : reason
}

export function detailName(type: string, name: string, value: unknown, t: TFunction): string {
  // 取込では、変わった数と作ったロールの数。ほかでは、変えた項目の名前の並びと足した行の数
  if (name === 'changed' && typeof value === 'number') return t('audit.details.changedCount')
  if (name === 'created' && type === 'ROLES_IMPORTED') return t('audit.details.createdRoles')
  return has(ja.audit.details, name) ? t(`audit.details.${name satisfies DetailName}`) : name
}

/** 変えた項目の名前 */
export function fieldName(name: string, t: TFunction): string {
  return has(ja.audit.fields, name) ? t(`audit.fields.${name satisfies FieldName}`) : name
}

/** 決まった語で残してある値を、画面の言語にする。人が付けた名前などは、そのまま返す */
export function valueText(type: string, name: string, value: unknown, t: TFunction): string {
  if (Array.isArray(value))
    return value.map((item) => (name === 'changed' ? fieldName(String(item), t) : String(item))).join(', ')
  if (typeof value === 'object' && value !== null) {
    return Object.entries(value)
      .map(([key, item]) => `${fieldName(key, t)}: ${valueText(type, key, item, t)}`)
      .join(' / ')
  }
  const text = String(value)
  switch (name) {
    case 'field': {
      const field = text.toLowerCase()
      return has(ja.permissions.values, field) ? t(`permissions.values.${field}`) : text
    }
    case 'source':
      return has(ja.dsl.sources, text) ? t(`dsl.sources.${text}`) : text
    case 'brand':
      return has(ja.appearance.brands, text) ? t(`appearance.brands.${text}`) : text
    case 'fontFamily':
      return has(ja.appearance.fonts, text) ? t(`appearance.fonts.${text}`) : text
    case 'before':
    case 'after':
      return type === 'ROLE_PERMISSION_CHANGED' ? permissionValue(text, t) : text
    default:
      return typeof value === 'number' ? value.toLocaleString() : text
  }
}

function permissionValue(value: string, t: TFunction): string {
  if (has(ja.permissions.level, value)) return t(`permissions.level.${value}`)
  switch (value) {
    case 'ALLOW':
      return t('permissions.allow')
    case 'DENY':
      return t('permissions.deny')
    default:
      return t('permissions.unsetShort')
  }
}
