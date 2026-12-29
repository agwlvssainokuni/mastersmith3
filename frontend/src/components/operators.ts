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

/** 比べ方（REC-011）。列ごとに使えるものは、サーバーの定義が決める */
export type Operator =
  | 'EQ'
  | 'NE'
  | 'LT'
  | 'LE'
  | 'GT'
  | 'GE'
  | 'BETWEEN'
  | 'IN'
  | 'CONTAINS'
  | 'NOT_CONTAINS'
  | 'STARTS_WITH'
  | 'ENDS_WITH'
  | 'IS_NULL'
  | 'IS_NOT_NULL'

/** 並べる順。よく使うものを先に出す */
const ORDER: Operator[] = [
  'CONTAINS',
  'EQ',
  'NE',
  'GE',
  'LE',
  'GT',
  'LT',
  'BETWEEN',
  'NOT_CONTAINS',
  'STARTS_WITH',
  'ENDS_WITH',
  'IN',
  'IS_NULL',
  'IS_NOT_NULL',
]

/** 列に使える比べ方を、並べる順にする。先頭が、列を選んだときの初めの値 */
export function operatorsOf(column: { operators: Operator[]; options: unknown[] }): Operator[] {
  const operators = ORDER.filter((operator) => column.operators.includes(operator))
  // 選択肢のある列は、選んで比べるのがいちばん多い
  return column.options.length > 0 && operators.includes('EQ')
    ? ['EQ', ...operators.filter((operator) => operator !== 'EQ')]
    : operators
}

/** 比べ方が要る値の数。いくつでもよければ null */
export function valueCount(operator: Operator): number | null {
  if (operator === 'IS_NULL' || operator === 'IS_NOT_NULL') return 0
  if (operator === 'IN') return null
  return operator === 'BETWEEN' ? 2 : 1
}

export function isOperator(text: string): text is Operator {
  return ORDER.some((operator) => operator === text)
}
