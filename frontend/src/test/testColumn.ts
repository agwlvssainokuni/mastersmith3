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

import type { ColumnDefinition } from '../api/types'

/** テスト用の列。違うところだけを書く */
export function testColumn(name: string, changes: Partial<ColumnDefinition> = {}): ColumnDefinition {
  return {
    name,
    label: { ja: '', en: '' },
    type: 'varchar',
    valueType: 'STRING',
    maxLength: null,
    precision: null,
    scale: null,
    nullable: true,
    primaryKey: false,
    required: false,
    shown: true,
    secret: false,
    formPart: 'text',
    list: { visible: true, order: null, width: null, sortable: true, format: null },
    search: null,
    detailVisible: true,
    operators: ['EQ', 'NE', 'IN', 'CONTAINS', 'IS_NULL', 'IS_NOT_NULL'],
    options: [],
    validations: [],
    reference: null,
    update: null,
    create: null,
    ...changes,
  }
}
